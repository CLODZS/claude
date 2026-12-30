package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

public final class Photos extends App {
    private static final double TOP = 118, CELL = Phone.SW / 3.0;
    private static final BufferedImage BROKEN = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
    private final ExecutorService loader = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Pocket Phone photos");
        t.setDaemon(true);
        return t;
    });
    private final Map<Path, BufferedImage> thumbs = new ConcurrentHashMap<>();
    private List<Path> files;
    private int view = -1;
    private volatile BufferedImage full;
    private double scroll, from, fromScroll, confirm, saved;

    public Photos() {
        super("photos", "Photos");
    }

    public void refresh() {
        List<Path> out = new ArrayList<>();
        Path dir = phone.store.dir.resolve("photos");
        if (Files.isDirectory(dir)) {
            try (var s = Files.list(dir)) {
                s.filter(p -> p.toString().endsWith(".png")).sorted(Comparator.reverseOrder()).forEach(out::add);
            } catch (Exception e) {
                System.err.println("[PocketPhone] Could not list photos: " + e);
            }
        }
        files = out;
    }

    /** Thumbnail, or null while it is still loading. */
    private BufferedImage thumb(Path p) {
        BufferedImage t = thumbs.get(p);
        if (t == null) {
            t = BROKEN;
            thumbs.put(p, BROKEN);
            loader.execute(() -> {
                try {
                    BufferedImage src = ImageIO.read(p.toFile());
                    int w = 230, h = Math.max(1, src.getHeight() * w / src.getWidth());
                    BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                    new Gfx(out.createGraphics()).image(src, 0, 0, w, h);
                    thumbs.put(p, out);
                } catch (Exception e) {
                    // Leaves the grey placeholder.
                }
            });
        }
        return t == BROKEN ? null : t;
    }

    public BufferedImage latest() {
        if (files == null) refresh();
        return files.isEmpty() ? null : thumb(files.get(0));
    }

    @Override
    public void onOpen() {
        view = -1;
        refresh();
    }

    private void show(int i) {
        if (i < 0 || i >= files.size()) return;
        view = i;
        confirm = saved = 0;
        full = null;
        Path p = files.get(i);
        loader.execute(() -> {
            try {
                BufferedImage img = ImageIO.read(p.toFile());
                phone.run(() -> {
                    if (view >= 0 && view < files.size() && files.get(view).equals(p)) full = img;
                });
            } catch (Exception e) {
                // Thumbnail stays up instead.
            }
        });
    }

    @Override
    public boolean back() {
        if (view < 0) return false;
        view = -1;
        full = null;
        return true;
    }

    @Override
    public void swipe(Dir d) {
        if (view >= 0 && d.dx != 0) show(view - d.dx);
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        Dir d = Keys.dir(key);
        if (view >= 0 && d != null) show(view + d.dx);
        return true;
    }

    @Override
    public void update(double dt) {
        confirm = Math.max(0, confirm - dt);
        saved = Math.max(0, saved - dt);
    }

    @Override
    public void scroll(double a) {
        if (view >= 0) show(view - (int) Math.signum(a));
        else scroll -= a * 45;
    }

    @Override
    public void press(double x, double y) {
        from = y;
        fromScroll = scroll;
    }

    @Override
    public void drag(double x, double y) {
        if (view < 0) scroll = fromScroll - (y - from);
    }

    @Override
    public void tap(double x, double y) {
        if (view < 0) {
            if (y < TOP) return;
            show((int) ((y - TOP + scroll) / CELL) * 3 + (int) Math.min(2, x / CELL));
            return;
        }
        if (y < 96 && x < 100) back();
        else if (y > Phone.BOTTOM - 60) {
            Path p = files.get(view);
            if (x < Phone.SW / 2.0) {
                phone.store.data.photoWallpaper = p.getFileName().toString();
                phone.store.touch();
                saved = 2;
            } else if (confirm <= 0) confirm = 2.5;
            else {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception e) {
                    System.err.println("[PocketPhone] Could not delete photo: " + e);
                }
                thumbs.remove(p);
                back();
                refresh();
            }
        }
    }

    @Override
    public void draw(Gfx g) {
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, Theme.BG);
        if (view >= 0 && view < files.size()) {
            BufferedImage img = full != null ? full : thumb(files.get(view));
            if (img != null) {
                double w = Phone.SW, h = w * img.getHeight() / img.getWidth(), max = Phone.BOTTOM - 70 - 100;
                if (h > max) {
                    w = w * max / h;
                    h = max;
                }
                g.image(img, (Phone.SW - w) / 2, 100 + (max - h) / 2, w, h);
            }
            g.stroke(3, Theme.BLUE, 27, 66, 19, 74, 27, 82);
            g.text("Photos", 34, 74, 16, Gfx.REGULAR, Theme.BLUE);
            g.right(view + 1 + " of " + files.size(), Phone.SW - 22, 74, 13, Gfx.REGULAR, Theme.DIM);
            g.center(saved > 0 ? "Wallpaper set" : "Set as wallpaper", Phone.SW * 0.28, Phone.BOTTOM - 32, 14, Gfx.SEMI, saved > 0 ? Theme.GREEN : Theme.BLUE);
            g.center(confirm > 0 ? "Tap again to delete" : "Delete", Phone.SW * 0.76, Phone.BOTTOM - 32, 14, Gfx.SEMI, Theme.RED);
            return;
        }
        double rows = Math.ceil(files.size() / 3.0);
        scroll = Math.max(0, Math.min(scroll, rows * CELL - (Phone.SH - TOP)));
        for (int i = 0; i < files.size(); i++) {
            double x = i % 3 * CELL, y = TOP + i / 3 * CELL - scroll;
            if (y < TOP - CELL || y > Phone.SH) continue;
            BufferedImage t = thumb(files.get(i));
            if (t != null) g.cover(t, x + 1, y + 1, CELL - 2, CELL - 2, 3);
            else g.rrect(x + 1, y + 1, CELL - 2, CELL - 2, 3, Theme.CARD);
        }
        g.rect(-3, -3, Phone.SW + 6, TOP, Theme.BG);
        g.text("Photos", 20, 84, 32, Gfx.BOLD, Theme.TEXT);
        if (files.isEmpty()) g.center("Take some photos with the Camera app", Phone.SW / 2.0, 340, 14, Gfx.REGULAR, Theme.DIM);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.rect(x, y, s, s, 0xFFFFFF);
        int[] c = {0xFF9F0A, 0xFFD60A, 0x9BD62D, 0x30C48D, 0x32ADE6, 0x5E6AD2, 0xBF5AF2, 0xFF375F};
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            g.circle(x + s / 2 + Math.sin(a) * s * .22, y + s / 2 - Math.cos(a) * s * .22, s * .14, Gfx.alpha(c[i], .82));
        }
    }
}
