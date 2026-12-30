package com.clodzs.phone.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/**
 * Shows a web page inside the phone by running the player's own Chrome or Edge without a window and streaming its
 * picture over the DevTools protocol. It uses a separate profile, so the player's normal browser is never touched,
 * and DevTools only listens on this computer.
 */
public final class Browser {
    public enum State { OFF, STARTING, READY, FAILED }

    private static final double SHARP = 2;
    private final Path profile;
    private final int width, height;
    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Pocket Phone browser");
        t.setDaemon(true);
        return t;
    });
    private final java.util.Map<Integer, Consumer<JsonObject>> replies = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile Process process;
    private volatile WebSocket socket;
    private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);
    private int nextId = 1;
    private boolean streaming;
    /** Bumped on every start and stop, so late callbacks from an old browser are ignored. */
    private volatile int session;

    public volatile State state = State.OFF;
    public volatile String error = "";
    public volatile BufferedImage frame;
    public volatile int frames;

    static {
        ImageIO.setUseCache(false);
    }

    public Browser(Path profile, int width, int height) {
        this.profile = profile;
        this.width = width;
        this.height = height;
        Runtime.getRuntime().addShutdownHook(new Thread(this::kill));
    }

    // --- finding a browser ---

    public static Path find(String override) {
        List<String> c = new ArrayList<>();
        if (override != null && !override.isBlank()) c.add(override);
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            for (String base : new String[]{System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), System.getenv("LOCALAPPDATA")}) {
                if (base == null) continue;
                c.add(base + "\\Google\\Chrome\\Application\\chrome.exe");
                c.add(base + "\\Microsoft\\Edge\\Application\\msedge.exe");
                c.add(base + "\\BraveSoftware\\Brave-Browser\\Application\\brave.exe");
            }
        } else if (os.contains("mac")) {
            for (String n : new String[]{"Google Chrome", "Microsoft Edge", "Brave Browser", "Chromium"}) {
                c.add("/Applications/" + n + ".app/Contents/MacOS/" + n);
                c.add(System.getProperty("user.home") + "/Applications/" + n + ".app/Contents/MacOS/" + n);
            }
        } else {
            for (String dir : System.getenv().getOrDefault("PATH", "").split(File.pathSeparator)) {
                for (String n : new String[]{"google-chrome", "google-chrome-stable", "chromium", "chromium-browser", "microsoft-edge", "brave-browser"}) {
                    c.add(dir + "/" + n);
                }
            }
        }
        for (String s : c) {
            try {
                Path p = Path.of(s);
                if (Files.isRegularFile(p) && Files.isExecutable(p)) return p;
            } catch (Exception e) {
                // Malformed path, try the next one.
            }
        }
        return null;
    }

    // --- lifecycle ---

    /** script runs in every page before its own code. */
    public void start(Path exe, String url, String script) {
        if (state == State.STARTING || state == State.READY) return;
        state = State.STARTING;
        error = "";
        frame = null;
        int mine = ++session;
        exec.execute(() -> {
            try {
                launch(exe, url, script, mine);
            } catch (Exception e) {
                System.err.println("[PocketPhone] Browser failed: " + e);
                if (mine == session) fail("The browser did not start.");
            }
        });
    }

    private void launch(Path exe, String url, String script, int mine) throws Exception {
        Files.createDirectories(profile);
        Path portFile = profile.resolve("DevToolsActivePort");
        Files.deleteIfExists(portFile);
        List<String> cmd = new ArrayList<>(List.of(exe.toString(), "--headless=new", "--remote-debugging-port=0",
            "--user-data-dir=" + profile.toAbsolutePath(), "--no-first-run", "--no-default-browser-check", "--hide-scrollbars",
            "--autoplay-policy=no-user-gesture-required", "--window-size=" + width + "," + height,
            // Renders sharper than one pixel per point. The emulated scale factor does not affect the video stream.
            "--force-device-scale-factor=" + SHARP));
        // Extra flags are only used by the automated tests.
        for (String extra : System.getProperty("pocketphone.browserArgs", "").split(" ")) if (!extra.isBlank()) cmd.add(extra);
        cmd.add("about:blank");
        Process p = new ProcessBuilder(cmd).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        process = p;
        if (mine != session) {
            kill();
            return;
        }
        String port = null;
        for (int i = 0; i < 200 && port == null; i++) {
            Thread.sleep(100);
            if (Files.exists(portFile)) {
                List<String> lines = Files.readAllLines(portFile);
                if (lines.size() >= 2) port = lines.get(0).trim();
            }
            if (port == null && !p.isAlive()) throw new IllegalStateException("exited with code " + p.exitValue());
            if (mine != session) return;
        }
        if (port == null) throw new IllegalStateException("no DevTools port");
        // Straight to localhost, never through a system proxy.
        HttpClient http = HttpClient.newBuilder().proxy(ProxySelector.of(null)).build();
        String list = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/json/list")).build(),
            HttpResponse.BodyHandlers.ofString()).body();
        String ws = null;
        JsonArray targets = JsonParser.parseString(list).getAsJsonArray();
        for (var t : targets) {
            JsonObject o = t.getAsJsonObject();
            if (o.get("type").getAsString().equals("page")) ws = o.get("webSocketDebuggerUrl").getAsString();
        }
        if (ws == null) throw new IllegalStateException("no page");
        socket = http.newWebSocketBuilder().buildAsync(URI.create(ws), new Listener(mine)).get(10, TimeUnit.SECONDS);

        String agent = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + major(http, port) + ".0.0.0 Mobile Safari/537.36";
        send("Emulation.setUserAgentOverride", obj("userAgent", agent));
        JsonObject metrics = obj("width", width, "height", height, "mobile", true);
        metrics.addProperty("deviceScaleFactor", 0);
        send("Emulation.setDeviceMetricsOverride", metrics);
        send("Emulation.setTouchEmulationEnabled", obj("enabled", true, "maxTouchPoints", 1));
        send("Page.enable", obj());
        send("Page.addScriptToEvaluateOnNewDocument", obj("source", script));
        send("Page.navigate", obj("url", url));
        state = State.READY;
        stream(true);
    }

    private static String major(HttpClient http, String port) throws Exception {
        String v = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/json/version")).build(),
            HttpResponse.BodyHandlers.ofString()).body();
        return JsonParser.parseString(v).getAsJsonObject().get("Browser").getAsString().replaceAll("^.*/(\\d+)\\..*$", "$1");
    }

    private void fail(String why) {
        kill();
        error = why;
        state = State.FAILED;
    }

    public void stop() {
        session++;
        state = State.OFF;
        frame = null;
        kill();
    }

    private void kill() {
        streaming = false;
        socket = null;
        replies.clear();
        Process p = process;
        process = null;
        if (p == null) return;
        p.descendants().forEach(ProcessHandle::destroy);
        p.destroy();
    }

    // --- talking to the page ---

    private static JsonObject obj(Object... kv) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] instanceof Number n) o.addProperty((String) kv[i], n);
            else if (kv[i + 1] instanceof Boolean b) o.addProperty((String) kv[i], b);
            else o.addProperty((String) kv[i], (String) kv[i + 1]);
        }
        return o;
    }

    private void send(String method, JsonObject params) {
        send(method, params, null);
    }

    private synchronized void send(String method, JsonObject params, Consumer<JsonObject> reply) {
        WebSocket s = socket;
        if (s == null) return;
        int id = nextId++;
        if (reply != null) replies.put(id, reply);
        JsonObject m = obj("id", id, "method", method);
        m.add("params", params);
        String text = m.toString();
        // A WebSocket only accepts one message at a time.
        sending = sending.handle((a, b) -> null).thenCompose(x -> s.sendText(text, true));
    }

    public void eval(String js) {
        send("Runtime.evaluate", obj("expression", js));
    }

    public void eval(String js, Consumer<String> result) {
        send("Runtime.evaluate", obj("expression", js, "returnByValue", true), r -> {
            JsonObject o = r.getAsJsonObject("result");
            o = o == null ? null : o.getAsJsonObject("result");
            result.accept(o != null && o.has("value") ? o.get("value").getAsString() : "");
        });
    }

    public synchronized void stream(boolean on) {
        if (on == streaming) return;
        streaming = on;
        if (on) send("Page.startScreencast", obj("format", "jpeg", "quality", 90, "maxWidth", (int) (width * SHARP), "maxHeight", (int) (height * SHARP)));
        else send("Page.stopScreencast", obj());
    }

    /** type is touchStart, touchMove or touchEnd. */
    public void touch(String type, double x, double y) {
        JsonObject o = obj("type", type);
        JsonArray points = new JsonArray();
        if (!type.equals("touchEnd")) points.add(obj("x", Math.max(0, Math.min(width - 1, x)), "y", Math.max(0, Math.min(height - 1, y))));
        o.add("touchPoints", points);
        send("Input.dispatchTouchEvent", o);
    }

    public void pressKey(String key, int code) {
        for (String t : new String[]{"rawKeyDown", "keyUp"}) send("Input.dispatchKeyEvent", obj("type", t, "key", key, "code", key, "windowsVirtualKeyCode", code));
    }

    /**
     * A thumb swipe up (next video) or down (previous). It slows down before letting go: a fast release adds momentum,
     * which can carry the page past two videos when the computer is busy.
     */
    public void flick(boolean up) {
        double x = width / 2.0, from = height * (up ? 0.80 : 0.18), to = height * (up ? 0.16 : 0.82);
        touch("touchStart", x, from);
        int steps = 14;
        for (int i = 1; i <= steps; i++) {
            double left = 1 - i / (double) steps, y = from + (to - from) * (1 - left * left * left);
            exec.schedule(() -> touch("touchMove", x, y), i * 16L, TimeUnit.MILLISECONDS);
        }
        exec.schedule(() -> touch("touchEnd", 0, 0), steps * 16L + 30, TimeUnit.MILLISECONDS);
    }

    public void later(Runnable r, long ms) {
        exec.schedule(r, ms, TimeUnit.MILLISECONDS);
    }

    private final class Listener implements WebSocket.Listener {
        private final StringBuilder buf = new StringBuilder();
        private final int mine;

        Listener(int mine) {
            this.mine = mine;
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            buf.append(data);
            if (last) {
                String text = buf.toString();
                buf.setLength(0);
                try {
                    if (mine == session) message(JsonParser.parseString(text).getAsJsonObject());
                } catch (Exception e) {
                    System.err.println("[PocketPhone] Bad browser message: " + e);
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            if (mine == session) fail("The browser closed.");
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable e) {
            if (mine == session) fail("Lost the connection to the browser.");
        }
    }

    private void message(JsonObject m) throws Exception {
        if (m.has("id")) {
            Consumer<JsonObject> r = replies.remove(m.get("id").getAsInt());
            if (r != null) r.accept(m);
            return;
        }
        String method = m.get("method").getAsString();
        JsonObject p = m.getAsJsonObject("params");
        if (method.equals("Page.screencastFrame")) {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(p.get("data").getAsString())));
            if (img != null) {
                BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = rgb.createGraphics();
                g.drawImage(img, 0, 0, null);
                g.dispose();
                frame = rgb;
                frames++;
            }
            // Acknowledge after decoding: the browser then never sends faster than we can show.
            send("Page.screencastFrameAck", obj("sessionId", p.get("sessionId").getAsInt()));
        }
    }
}
