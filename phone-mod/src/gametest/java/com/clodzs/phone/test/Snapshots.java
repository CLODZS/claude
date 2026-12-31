package com.clodzs.phone.test;

import com.clodzs.phone.core.*;
import java.nio.file.*;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/** Drives the phone without Minecraft and saves a picture of every app. */
public final class Snapshots {
    static final class FakeHost implements Host {
        String clip = "pasted text";
        int notified;

        public Info info() { return new Info(true, 128, 71, -342, "Overworld", 14, 1130, 144, 42, "CLODZS", "Test SMP"); }
        public void sound(Sound s, float p) {}
        public void notify(String t, String x) { notified++; }
        public void takePhoto(Path f, Runnable d) { d.run(); }
        public void look(double x, double y) {}
        public void selfie(boolean on) {}
        public String keys() { return "Z, J, U"; }
        public void fixKeys() {}
        public void copy(String t) { clip = t; }
        public void paste(Consumer<String> r) { r.accept(clip); }
    }

    static Phone phone;
    static Path out;

    static void run(double seconds) {
        for (int i = 0; i < seconds * 60; i++) phone.step(1 / 60.0);
    }

    static void shot(String name) throws Exception {
        // Warm up first: the opening frames run before Java has optimised anything.
        for (int i = 0; i < 60; i++) phone.render(900);
        long t = System.nanoTime();
        for (int i = 0; i < 20; i++) phone.render(900);
        System.out.printf("%-16s %.1f ms per frame%n", name, (System.nanoTime() - t) / 2e7);
        ImageIO.write(phone.render(900), "png", out.resolve(name + ".png").toFile());
    }

    static void tap(double x, double y) {
        phone.press(x + Phone.BEZEL, y + Phone.BEZEL);
        phone.release(x + Phone.BEZEL, y + Phone.BEZEL);
        run(0.05);
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok: " + what);
    }

    public static void main(String[] a) throws Exception {
        out = Path.of(a[0]);
        Files.createDirectories(out);
        Path data = Files.createTempDirectory("phone");
        FakeHost host = new FakeHost();
        phone = new Phone(host, data);
        phone.setMode(Phone.Mode.OPEN);
        run(1);
        shot("home");
        for (String id : new String[]{"railrush", "flappy", "2048", "snake"}) {
            phone.launch(id);
            run(0.6);
            if (id.equals("railrush")) shot(id + "-start");
            phone.key(Keys.SPACE, false);
            run(0.9);
            if (id.equals("2048")) for (int i = 0; i < 60; i++) {
                phone.key(new int[]{Keys.LEFT, Keys.DOWN, Keys.RIGHT, Keys.DOWN}[i % 4], false);
                run(0.12);
            }
            if (id.equals("flappy")) for (int i = 0; i < 5; i++) {
                phone.key(Keys.SPACE, false);
                run(0.6);
            }
            if (id.equals("snake")) {
                phone.key(Keys.RIGHT, false);
                run(0.7);
                phone.key(Keys.UP, false);
                run(0.25);
            }
            shot(id);
            run(4);
            shot(id + "-later");
        }
        phone.launch("connect4");
        run(0.5);
        for (int c : new int[]{3, 3, 2}) {
            tap(13 + c * 45 + 22, 300);
            run(2);
        }
        shot("connect4");
        phone.launch("notes");
        run(0.5);
        tap(Phone.SW - 44, Phone.BOTTOM - 40);
        check(phone.typing(), "a new note takes keyboard input");
        phone.type("Base location");
        phone.key(Keys.ENTER, false);
        run(0.1);
        tap(80, Phone.BOTTOM - 25);
        phone.key(Keys.ENTER, false);
        phone.type("Trade 32 diamonds for the netherite upgrade, then meet at spawn. Bring food!!");
        phone.key(Keys.BACKSPACE, false);
        run(0.1);
        String text = phone.store.data.notes.get(0).text;
        check(text.equals("Base location\n128, 71, -342 (Overworld)\nTrade 32 diamonds for the netherite upgrade, then meet at spawn. Bring food!"), "typing, coords and backspace");
        // Moving around several lines before a redraw must not break the editor.
        for (int k : new int[]{Keys.UP, Keys.HOME, Keys.UP, Keys.END, Keys.LEFT, Keys.DELETE, Keys.DOWN, Keys.DOWN, Keys.DOWN, Keys.END}) phone.key(k, false);
        phone.key(Keys.V, true);
        run(0.1);
        shot("notes-edit");
        phone.back();
        run(0.1);
        shot("notes");
        phone.setMode(Phone.Mode.HIDDEN);
        run(0.1);
        check(new Store(data).data.notes.size() == 1, "notes survive a restart");
        phone.setMode(Phone.Mode.OPEN);
        phone.launch("calc");
        run(0.5);
        phone.type("1"); phone.type("7"); phone.type("2"); phone.type("*"); phone.type("3");
        phone.key(Keys.ENTER, false);
        run(0.3);
        shot("calc");
        for (String id : new String[]{"clock", "settings", "camera", "photos"}) {
            phone.launch(id);
            run(0.5);
            shot(id);
        }
        phone.run(phone::home);
        run(0.5);
        for (int i = 1; i < 6; i++) {
            phone.store.data.wallpaper = i;
            shot("wall" + i);
        }
        phone.launch("clock");
        run(0.5);
        phone.key(Keys.RIGHT, false);
        run(0.1);
        shot("timer");
        Files.writeString(data.resolve("phone.json"), "{ broken");
        new Store(data);
        try (var s = Files.list(data)) {
            check(s.anyMatch(p -> p.getFileName().toString().startsWith("phone-damaged")), "a damaged save is kept, not overwritten");
        }
        System.exit(0);
    }
}
