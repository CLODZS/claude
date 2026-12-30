package com.clodzs.phone.core;

import com.clodzs.phone.apps.*;
import java.awt.AlphaComposite;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

/**
 * The phone itself: home screen, status bar, app switching and the frame loop. It knows nothing about Minecraft and
 * runs on its own thread, so a slow frame here never costs the game any FPS.
 */
public final class Phone {
    /** Whole phone, bezel included. */
    public static final int W = 360, H = 760;
    public static final int BEZEL = 9, SW = W - BEZEL * 2, SH = H - BEZEL * 2;
    /** Apps should keep their content between these. */
    public static final int TOP = 44, BOTTOM = SH - 26;
    private static final int RADIUS = 40;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("H:mm");

    public enum Mode { HIDDEN, OPEN, HELD }

    /** A finished picture in the ABGR order Minecraft textures use. */
    public record Frame(int w, int h, int[] pixels) {}

    private record Icon(App app, double x, double y) {}

    public final Host host;
    public final Store store;
    public final Clock clock;
    private final Map<String, App> apps = new LinkedHashMap<>();
    private final List<App> dock = new ArrayList<>(), grid = new ArrayList<>();
    private final List<Icon> icons = new ArrayList<>();
    private final ConcurrentLinkedQueue<Runnable> queue = new ConcurrentLinkedQueue<>();
    private final AtomicReference<Frame> ready = new AtomicReference<>(), spare = new AtomicReference<>();
    private volatile Mode mode = Mode.HIDDEN;
    private volatile boolean running = true, typing;
    private volatile int targetH = H;
    private volatile String currentId = "";
    private Thread thread;

    private App app;
    private App closing;
    private double anim = 1;
    private double originX, originY;
    private boolean homeGesture;
    private double saveTimer;
    private String bannerTitle = "", bannerText = "";
    private double banner;
    private BufferedImage canvas;
    private Gfx gfx;
    private final Shape bezel, glass, outside;

    public Phone(Host host, Path dir) {
        this.host = host;
        store = new Store(dir);
        clock = new Clock();
        for (App a : List.of(new RailRush(), new FlappyBee(), new Merge2048(), new Snake(), new ConnectFour(), new Photos(),
            clock, new Calculator(), new Settings())) add(a, grid);
        for (App a : List.of(new Shorts(), new Notes(), new Camera())) add(a, dock);
        Area ring = new Area(new RoundRectangle2D.Double(0, 0, W, H, 96, 96));
        ring.subtract(new Area(new RoundRectangle2D.Double(BEZEL, BEZEL, SW, SH, RADIUS * 2, RADIUS * 2)));
        bezel = ring;
        Area inner = new Area(new RoundRectangle2D.Double(3.4, 3.4, W - 6.8, H - 6.8, 89, 89));
        inner.intersect(ring);
        glass = inner;
        Area corners = new Area(new Rectangle2D.Double(-1, -1, W + 2, H + 2));
        corners.subtract(new Area(new RoundRectangle2D.Double(0.5, 0.5, W - 1, H - 1, 95, 95)));
        outside = corners;
    }

    private void add(App a, List<App> to) {
        a.phone = this;
        apps.put(a.id, a);
        to.add(a);
    }

    // --- called from the game ---

    public void start() {
        thread = new Thread(this::loop, "Pocket Phone");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    public void stop() {
        running = false;
        LockSupport.unpark(thread);
        try {
            thread.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public Mode mode() {
        return mode;
    }

    public boolean typing() {
        return typing;
    }

    /** Id of the app on screen, or an empty string on the home screen. */
    public String currentApp() {
        return currentId;
    }

    public void setMode(Mode m) {
        Mode old = mode;
        mode = m;
        run(() -> {
            if (app != null) {
                // Held in the hand, only apps that make sense without a mouse keep running.
                boolean was = old == Mode.OPEN || old == Mode.HELD && app.dockable();
                boolean now = m == Mode.OPEN || m == Mode.HELD && app.dockable();
                if (was && !now) app.onPause();
                if (!was && now) app.onResume();
            }
            if (m == Mode.HIDDEN) store.save();
        });
    }

    public void setPixelHeight(int h) {
        targetH = Math.max(200, Math.min(1500, h));
    }

    public void press(double x, double y) {
        run(() -> {
            homeGesture = y > H - BEZEL - 26;
            if (homeGesture || app == null) return;
            app.rawPress(x - BEZEL, y - BEZEL);
        });
    }

    public void drag(double x, double y) {
        run(() -> {
            if (!homeGesture && app != null) app.rawDrag(x - BEZEL, y - BEZEL);
        });
    }

    public void release(double x, double y) {
        run(() -> {
            if (homeGesture) {
                homeGesture = false;
                home();
            } else if (app != null) {
                app.rawRelease(x - BEZEL, y - BEZEL);
            } else {
                for (Icon i : icons) {
                    if (Gfx.in(x - BEZEL, y - BEZEL, i.x - 6, i.y - 6, 72, 88)) {
                        open(i.app.id);
                        return;
                    }
                }
            }
        });
    }

    public void scroll(double amount) {
        run(() -> {
            if (app != null) app.scroll(amount);
        });
    }

    public void key(int key, boolean ctrl) {
        run(() -> {
            if (app != null) app.key(key, ctrl);
        });
    }

    public void type(String s) {
        run(() -> {
            if (app != null) app.type(s);
        });
    }

    public void back() {
        run(() -> {
            if (app != null && !app.back()) home();
        });
    }

    /** Open an app straight from a keybind. */
    public void launch(String id) {
        run(() -> open(id));
    }

    public void quickNote() {
        run(() -> {
            open("notes");
            ((Notes) apps.get("notes")).create();
        });
    }

    public void run(Runnable r) {
        queue.add(r);
        LockSupport.unpark(thread);
    }

    /** Latest finished frame, or null if nothing changed. Give it back with {@link #recycle}. */
    public Frame poll() {
        return ready.getAndSet(null);
    }

    public void recycle(Frame f) {
        spare.set(f);
    }

    // --- phone thread ---

    public void open(String id) {
        App a = apps.get(id);
        if (a == null || a == app) return;
        if (app != null) app.onPause();
        originX = SW / 2.0;
        originY = SH / 2.0;
        for (Icon i : icons) {
            if (i.app == a) {
                originX = i.x + 30;
                originY = i.y + 30;
            }
        }
        app = a;
        currentId = id;
        closing = null;
        anim = 0;
        host.sound(Host.Sound.TAP, 1.3f);
        a.onOpen();
        if (mode == Mode.HIDDEN || mode == Mode.HELD && !a.dockable()) a.onPause();
    }

    public void home() {
        if (app == null) return;
        app.onPause();
        closing = app;
        app = null;
        currentId = "";
        anim = 0;
        host.sound(Host.Sound.TAP, 1f);
        store.save();
    }

    public App app(String id) {
        return apps.get(id);
    }

    public void sound(Host.Sound s, double pitch) {
        if (store.data.sounds) host.sound(s, (float) pitch);
    }

    /** A banner on the phone, and a game notification if the phone is away. */
    public void alert(String title, String text) {
        bannerTitle = title;
        bannerText = text;
        banner = 4;
        host.sound(Host.Sound.ALARM, 1f);
        if (mode == Mode.HIDDEN) host.notify(title, text);
    }

    private void loop() {
        long last = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            double dt = Math.min(0.05, (now - last) / 1e9);
            last = now;
            try {
                step(dt);
                if (mode != Mode.HIDDEN) publish(render(targetH));
            } catch (Throwable t) {
                // One broken app must not take the whole phone down with it.
                System.err.println("[PocketPhone] App error in " + (app == null ? "home" : app.id));
                t.printStackTrace();
                app = null;
                currentId = "";
                typing = false;
                bannerTitle = "App stopped";
                bannerText = "Something went wrong, sorry!";
                banner = 4;
            }
            int fps = mode == Mode.HIDDEN ? 4 : anim < 1 ? 60 : app == null ? 20 : app.fps();
            long left = 1_000_000_000L / fps - (System.nanoTime() - now);
            // Input wakes the thread early so the phone reacts right away, but games keep a steady pace.
            if (left > 0 && (queue.isEmpty() || fps >= 60)) LockSupport.parkNanos(left);
        }
        for (App a : apps.values()) {
            try {
                a.onPause();
                a.onShutdown();
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
        store.save();
    }

    /** Public so the test harness can drive the phone without a thread. */
    public void step(double dt) {
        for (Runnable r; (r = queue.poll()) != null; ) r.run();
        if (anim < 1) anim = Math.min(1, anim + dt / 0.2);
        else closing = null;
        clock.tick();
        if (app != null && (mode == Mode.OPEN || mode == Mode.HELD && app.dockable())) app.update(dt);
        typing = app != null && app.typing();
        banner = Math.max(0, banner - dt);
        saveTimer += dt;
        if (saveTimer > 2) {
            saveTimer = 0;
            store.save();
        }
    }

    public BufferedImage render(int h) {
        int w = (int) Math.round(h * (double) W / H);
        if (canvas == null || canvas.getHeight() != h) {
            canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            gfx = new Gfx(canvas.createGraphics());
        }
        var g = gfx.g;
        g.setTransform(new AffineTransform());
        g.setClip(null);
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, w, h);
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(w / (double) W, h / (double) H);
        // A plain rectangle: rounded clips make every drawing call several times slower. The shell trims the corners.
        g.clip(new Rectangle2D.Double(BEZEL - 3, BEZEL - 3, SW + 6, SH + 6));
        g.translate(BEZEL, BEZEL);
        screen();
        g.setTransform(new AffineTransform());
        g.setClip(null);
        g.scale(w / (double) W, h / (double) H);
        g.setComposite(AlphaComposite.Clear);
        g.fill(outside);
        g.setComposite(AlphaComposite.SrcOver);
        g.setTransform(new AffineTransform());
        g.drawImage(shell(w, h), 0, 0, null);
        return canvas;
    }

    private BufferedImage shellImage;

    /** The metal frame never changes, so it is painted once per size. */
    private BufferedImage shell(int w, int h) {
        if (shellImage != null && shellImage.getWidth() == w && shellImage.getHeight() == h) return shellImage;
        shellImage = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Gfx gfx = new Gfx(shellImage.createGraphics());
        var g = gfx.g;
        g.scale(w / (double) W, h / (double) H);
        // Polished metal rim, then the black glass border.
        gfx.gradient(bezel, 0, 0, W, H, 0xD9DBE0, 0x6B6E76, 0xB9BCC4, 0x4A4C53, 0xA4A7B0);
        g.setColor(Gfx.color(0x050506));
        g.fill(glass);
        gfx.outline(0.6, 0.6, W - 1.2, H - 1.2, 47.5, 1.2, Gfx.alpha(0xFFFFFF, 0.35));
        gfx.outline(3.1, 3.1, W - 6.2, H - 6.2, 45, 0.8, 0x2A2B30);
        return shellImage;
    }

    private void publish(BufferedImage img) {
        int n = img.getWidth() * img.getHeight();
        Frame f = spare.getAndSet(null);
        if (f == null || f.w != img.getWidth() || f.h != img.getHeight()) f = new Frame(img.getWidth(), img.getHeight(), new int[n]);
        int[] src = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < n; i++) {
            int c = src[i];
            f.pixels[i] = c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF;
        }
        Frame unseen = ready.getAndSet(f);
        if (unseen != null) spare.set(unseen);
    }

    private void screen() {
        App shown = app != null ? app : closing;
        double t = 1 - Math.pow(1 - anim, 3);
        if (closing != null && app == null) t = 1 - t;
        if (shown == null || t < 1) drawHome();
        if (shown != null && t > 0) {
            var g = gfx.g;
            AffineTransform old = g.getTransform();
            if (t < 1) {
                double s = 0.18 + 0.82 * t;
                double cx = originX + (SW / 2.0 - originX) * t, cy = originY + (SH / 2.0 - originY) * t;
                g.translate(cx - SW / 2.0 * s, cy - SH / 2.0 * s);
                g.scale(s, s);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, t * 1.6)));
            }
            Shape clip = g.getClip();
            g.clip(new Rectangle2D.Double(-3, -3, SW + 6, SH + 6));
            shown.draw(gfx);
            g.setClip(clip);
            g.setTransform(old);
            g.setComposite(AlphaComposite.SrcOver);
        }
        statusBar();
        gfx.rrect(SW / 2.0 - 58, SH - 12, 116, 5, 2.5, Gfx.alpha(0xFFFFFF, 0.9));
        if (banner > 0) {
            double y = 12 - 90 * Math.pow(Math.max(0, Math.max(banner - 3.75, 0.25 - banner)) / 0.25, 2);
            gfx.rrect(12, y, SW - 24, 62, 20, 0xF22C2C2E);
            gfx.text(gfx.fit(bannerTitle, SW - 60, 15, Gfx.SEMI), 30, y + 21, 15, Gfx.SEMI, Theme.TEXT);
            gfx.text(gfx.fit(bannerText, SW - 60, 13, Gfx.REGULAR), 30, y + 42, 13, Gfx.REGULAR, 0xD0D0D5);
        }
    }

    private void statusBar() {
        Host.Info i = host.info();
        gfx.text(LocalTime.now().format(TIME), 32, 24, 15, Gfx.SEMI, Theme.TEXT);
        // Grab handle: dragging the top of the phone moves it.
        gfx.rrect(SW / 2.0 - 40, 11, 80, 24, 12, 0x000000);
        gfx.circle(SW / 2.0 + 27, 23, 6.5, 0x10131C);
        gfx.ball(SW / 2.0 + 27, 23, 4, 0x1D2F57);
        gfx.circle(SW / 2.0 + 25.6, 21.4, 1.2, Gfx.alpha(0xFFFFFF, 0.7));
        int bars = !i.inWorld() ? 0 : i.ping() < 80 ? 4 : i.ping() < 160 ? 3 : i.ping() < 300 ? 2 : 1;
        for (int b = 0; b < 4; b++) {
            gfx.rrect(SW - 54 + b * 6, 28 - b * 3, 4, 3 + b * 3, 1, b < bars ? Theme.TEXT : Gfx.alpha(0xFFFFFF, 0.3));
        }
        gfx.right(i.fps() + " fps", SW - 62, 24, 11, Gfx.SEMI, Theme.TEXT);
    }

    private void drawHome() {
        BufferedImage photo = photoWallpaper();
        if (photo != null) gfx.cover(photo, -3, -3, SW + 6, SH + 6, 0);
        else {
            // Pixel for pixel, which is far quicker than a scaled draw.
            BufferedImage wall = wallpaperImage();
            AffineTransform t = gfx.g.getTransform();
            gfx.g.setTransform(new AffineTransform());
            double k = canvas.getHeight() / (double) H;
            gfx.g.drawImage(wall, (int) Math.floor((BEZEL - 3) * k), (int) Math.floor((BEZEL - 3) * k), null);
            gfx.g.setTransform(t);
        }
        Host.Info i = host.info();
        gfx.vgrad(18, 56, SW - 36, 130, 26, Gfx.alpha(0x000000, 0.26), Gfx.alpha(0x000000, 0.42));
        gfx.outline(18.5, 56.5, SW - 37, 129, 25.5, 1, Gfx.alpha(0xFFFFFF, 0.18));
        gfx.text(LocalTime.now().format(TIME), 36, 96, 44, Gfx.SEMI, Theme.TEXT);
        gfx.text(java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM")), 37, 131, 14, Gfx.SEMI, 0xE8E8EE);
        if (i.inWorld()) {
            gfx.text("Day " + i.day() + "  ·  " + i.x() + ", " + i.y() + ", " + i.z(), 37, 157, 13, Gfx.REGULAR, 0xE8E8EE);
            // Small sun or moon showing the in-game time.
            boolean day = i.minuteOfDay() >= 360 && i.minuteOfDay() < 1140;
            gfx.glow(SW - 62, 96, 32, day ? 0xFFC531 : 0xBFC8FF, 0.55);
            gfx.ball(SW - 62, 96, 15, day ? 0xFFC928 : 0xD5D9E8);
            if (!day) {
                gfx.circle(SW - 66, 92, 3, 0xB3B8CA);
                gfx.circle(SW - 57, 100, 4, 0xB3B8CA);
            }
            gfx.center(String.format("%d:%02d", i.minuteOfDay() / 60, i.minuteOfDay() % 60), SW - 62, 131, 13, Gfx.SEMI, Theme.TEXT);
        }
        icons.clear();
        for (int n = 0; n < grid.size(); n++) place(grid.get(n), 20 + n % 4 * 80.6, 210 + n / 4 * 94, true);
        gfx.vgrad(12, SH - 116, SW - 24, 88, 30, Gfx.alpha(0xFFFFFF, 0.34), Gfx.alpha(0xFFFFFF, 0.16));
        gfx.outline(12.5, SH - 115.5, SW - 25, 87, 29.5, 1, Gfx.alpha(0xFFFFFF, 0.35));
        double gap = (SW - 24.0) / dock.size();
        for (int n = 0; n < dock.size(); n++) place(dock.get(n), 12 + gap * (n + 0.5) - 30, SH - 102, false);
    }

    private BufferedImage wallImage;
    private String wallName = "";

    private BufferedImage builtIn;
    private String builtInKey = "";

    /** Painted once per size; the detail would be too slow to redraw every frame. */
    private BufferedImage wallpaperImage() {
        double s = canvas.getHeight() / (double) H;
        String key = store.data.wallpaper + "@" + canvas.getHeight();
        if (!key.equals(builtInKey)) {
            builtInKey = key;
            builtIn = new BufferedImage((int) Math.ceil((SW + 6) * s) + 1, (int) Math.ceil((SH + 6) * s) + 1, BufferedImage.TYPE_INT_RGB);
            Gfx wg = new Gfx(builtIn.createGraphics());
            wallpaper(wg, store.data.wallpaper, 0, 0, builtIn.getWidth(), builtIn.getHeight());
            // A touch of shade keeps white text readable on the bright ones.
            wg.rect(0, 0, builtIn.getWidth(), builtIn.getHeight(), Gfx.alpha(0x000000, 0.14));
        }
        return builtIn;
    }

    private BufferedImage photoWallpaper() {
        String name = store.data.photoWallpaper;
        if (!name.equals(wallName)) {
            wallName = name;
            wallImage = null;
            if (!name.isEmpty()) {
                try {
                    wallImage = javax.imageio.ImageIO.read(store.dir.resolve("photos").resolve(name).toFile());
                } catch (Exception e) {
                    // Photo deleted: fall back to the built-in wallpaper.
                }
            }
        }
        return wallImage;
    }

    private void place(App a, double x, double y, boolean label) {
        icons.add(new Icon(a, x, y));
        gfx.shadow(x, y + 3, 60, 60, 14, 9, 0.38);
        drawIcon(gfx, a, x, y, 60);
        if (label) {
            gfx.center(a.name, x + 30, y + 73, 11.5, Gfx.SEMI, Gfx.alpha(0x000000, 0.6));
            gfx.center(a.name, x + 30.6, y + 72.6, 11.5, Gfx.SEMI, Gfx.alpha(0x000000, 0.35));
        }
        if (label) gfx.center(a.name, x + 30, y + 72, 11.5, Gfx.SEMI, Theme.TEXT);
    }

    private static final Map<String, BufferedImage> ICONS = new java.util.HashMap<>();

    /** Icons are masked once at the exact pixel size so their corners stay smooth. */
    public static void drawIcon(Gfx g, App a, double x, double y, double s) {
        int px = (int) Math.max(8, Math.round(s * g.g.getTransform().getScaleX()));
        BufferedImage img = ICONS.computeIfAbsent(a.id + px, k -> {
            BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
            Gfx ig = new Gfx(out.createGraphics());
            ig.rrect(0, 0, px, px, px * 0.23, 0xFFFFFF);
            ig.g.setComposite(AlphaComposite.SrcAtop);
            ig.g.scale(px / 60.0, px / 60.0);
            a.icon(ig, 0, 0, 60);
            // Light from above gives every icon the same slightly raised look.
            ig.vgrad(0, 0, 60, 30, 0, Gfx.alpha(0xFFFFFF, 0.20), 0x01FFFFFF);
            ig.vgrad(0, 38, 60, 22, 0, 0x01000000, Gfx.alpha(0x000000, 0.16));
            ig.outline(0.6, 0.6, 58.8, 58.8, 13.4, 1.2, Gfx.alpha(0xFFFFFF, 0.28));
            return out;
        });
        g.image(img, x, y, s, s);
    }

    public static final String[] WALLPAPERS = {"Dusk", "Cherry", "Ocean", "The End", "Nether", "Meadow"};
    /** Sky top, sky middle, horizon light, far ridge, near ridge, 1 for a starry sky. */
    private static final int[][] WALL = {
        {0x1B1440, 0x8E3B7E, 0xFFB27A, 0xA0567F, 0x1A1030, 1}, {0xD9689C, 0xF39ABB, 0xFFC7BE, 0xE58DB4, 0x7A2F63, 0},
        {0x0A2A66, 0x1E86C8, 0xBFF3EE, 0x3FA3C4, 0x062447, 0}, {0x05030C, 0x24103F, 0xB987E0, 0x5B3A86, 0x0B0616, 1},
        {0x16040A, 0x8C1F14, 0xFFB03A, 0x9C3015, 0x1C0506, 0}, {0x2675CF, 0x6FB2E3, 0xF3DC9A, 0x6FB07A, 0x1F5B34, 0}};

    public static void wallpaper(Gfx g, int n, double x, double y, double w, double h) {
        n = Math.floorMod(n, WALL.length);
        int[] c = WALL[n];
        var clip = g.g.getClip();
        g.g.clip(new Rectangle2D.Double(x, y, w, h));
        double u = Math.max(w, h * 0.46);
        g.gradient(new Rectangle2D.Double(x, y, w, h * 0.72), x, y, x, y + h * 0.72, c[0], c[1], c[2]);
        g.rect(x, y + h * 0.72 - 1, w, h * 0.28 + 1, c[2]);
        java.util.Random r = new java.util.Random(n * 77 + 5);
        if (c[5] == 1) {
            for (int i = 0; i < 90; i++) {
                double sy = r.nextDouble();
                g.circle(x + r.nextDouble() * w, y + sy * sy * h * 0.55, u * (0.0012 + r.nextDouble() * 0.0026), Gfx.alpha(0xFFFFFF, (0.25 + r.nextDouble() * 0.7) * (1 - sy * 0.8)));
            }
        }
        double sx = x + w * 0.68, sunY = y + h * 0.53;
        g.glow(sx, sunY, u * 0.75, c[2], 0.75);
        g.glow(sx, sunY, u * 0.22, 0xFFFFFF, 0.8);
        g.circle(sx, sunY, u * 0.085, Gfx.mix(c[2], 0xFFFFFF, 0.65));
        // Thin cloud streaks.
        for (int i = 0; i < 7; i++) {
            double cw = u * (0.3 + r.nextDouble() * 0.5), cx = x + r.nextDouble() * w, cy = y + h * (0.24 + r.nextDouble() * 0.28);
            for (int k = 0; k < 4; k++) g.oval(cx + (r.nextDouble() - 0.5) * cw * 0.5, cy + k * u * 0.006, cw * (0.5 - k * 0.08), u * 0.010, Gfx.alpha(0xFFFFFF, 0.055));
        }
        // Mountain ridges: layered noise, hazier the further away they are.
        int layers = 5;
        for (int l = 0; l < layers; l++) {
            double t = l / (layers - 1.0), base = h * (0.60 + t * 0.26), amp = h * (0.055 + t * 0.03);
            double p1 = r.nextDouble() * 9, p2 = r.nextDouble() * 9, p3 = r.nextDouble() * 9;
            int steps = 160;
            double[] pts = new double[(steps + 3) * 2];
            for (int i = 0; i <= steps; i++) {
                double q = i / (double) steps * w / u;
                double v = Math.sin(q * 4.1 + p1) + 0.5 * Math.abs(Math.sin(q * 9.3 + p2)) + 0.22 * Math.sin(q * 23 + p3) + 0.10 * Math.sin(q * 61 + p1 * 3);
                pts[i * 2] = x + w * i / steps;
                pts[i * 2 + 1] = y + base - amp * v;
            }
            pts[steps * 2 + 2] = x + w;
            pts[steps * 2 + 3] = pts[steps * 2 + 5] = y + h + 1;
            pts[steps * 2 + 4] = x;
            int top = Gfx.mix(c[3], c[4], t), low = l == layers - 1 ? Gfx.mix(c[4], 0, 0.35) : Gfx.mix(top, c[2], 0.45 * (1 - t));
            g.polyGrad(x, y + base - amp * 1.6, x, y + base + h * 0.13, top, low, pts);
        }
        g.g.setClip(clip);
    }
}
