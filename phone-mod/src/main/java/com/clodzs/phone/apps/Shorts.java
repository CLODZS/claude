package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import com.clodzs.phone.web.Browser;
import java.awt.image.BufferedImage;
import java.nio.file.Path;

/** YouTube Shorts, played by the player's own browser running in the background. Keeps playing while held in hand. */
public final class Shorts extends App {
    private static final int VY = Phone.TOP, VH = Phone.BOTTOM - 52 - Phone.TOP;
    private static final String URL = "https://m.youtube.com/shorts";
    /** Keeps every video on the page at our volume and pause state, even after YouTube swaps players. */
    private static final String SCRIPT = """
        window.__phone = window.__phone || {vol: 0.6, paused: false};
        window.__phoneTick = () => {
          for (const v of document.querySelectorAll('video')) {
            const p = window.__phone;
            if (p.vol > 0 && v.muted) v.muted = false;
            if (Math.abs(v.volume - p.vol) > 0.01) v.volume = p.vol;
            if (p.paused && !v.paused) v.pause();
          }
        };
        window.__phonePlay = () => {
          let best = null, area = 0;
          for (const v of document.querySelectorAll('video')) {
            const r = v.getBoundingClientRect();
            const h = Math.min(innerHeight, r.bottom) - Math.max(0, r.top);
            if (h > area) { area = h; best = v; }
          }
          if (best) best.play().catch(() => {});
        };
        addEventListener('scroll', () => { window.__phoneMoved = true; }, true);
        setInterval(() => window.__phoneTick(), 250);
        """;
    private Browser web;
    private boolean paused, noBrowser, touching;
    private double cooldown, volShow, spin;
    /** Bumped on every resume so an old idle shutdown does not fire. */
    private volatile int visit, swipes;

    public Shorts() {
        super("shorts", "Shorts");
    }

    @Override
    public boolean dockable() {
        return true;
    }

    @Override
    public int fps() {
        return 60;
    }

    private void start() {
        Path exe = Browser.find(phone.store.data.browserPath);
        noBrowser = exe == null;
        if (noBrowser) return;
        if (web == null) web = new Browser(phone.store.dir.resolve("browser"), Phone.SW, VH);
        paused = false;
        web.start(exe, System.getProperty("pocketphone.shortsUrl", URL),
            SCRIPT.replace("vol: 0.6", "vol: " + phone.store.data.volume / 100.0));
    }

    private boolean ready() {
        return web != null && web.state == Browser.State.READY;
    }

    @Override
    public void onOpen() {
        onResume();
    }

    @Override
    public void onResume() {
        visit++;
        if (!ready()) {
            start();
            return;
        }
        web.stream(true);
        if (!paused) play(true);
    }

    @Override
    public void onPause() {
        int v = ++visit;
        if (web == null) return;
        play(false);
        web.stream(false);
        // Do not leave a browser eating memory once you are clearly done watching.
        web.later(() -> {
            if (visit == v) web.stop();
        }, 180_000);
    }

    @Override
    public void onShutdown() {
        if (web != null) web.stop();
    }

    private void play(boolean on) {
        web.eval("window.__phone && (window.__phone.paused = " + !on + ", window.__phoneTick(), " + on + " && window.__phonePlay())");
    }

    /** Also called by the keybinds while the phone is held. */
    public void step(boolean next) {
        if (!ready() || cooldown > 0) return;
        cooldown = 0.45;
        if (paused) toggle();
        int mine = ++swipes;
        web.eval("window.__phoneMoved = false, location.href", before -> {
            web.flick(next);
            // If the swipe did nothing (page layouts change), try the keyboard shortcut instead.
            // Only when nothing moved at all, or a slow computer would skip two videos.
            web.later(() -> web.eval("window.__phoneMoved ? '' : location.href", after -> {
                if (mine == swipes && !before.isEmpty() && before.equals(after)) web.pressKey(next ? "ArrowDown" : "ArrowUp", next ? 40 : 38);
            }), 1500);
        });
    }

    public void toggle() {
        if (!ready()) return;
        paused = !paused;
        play(!paused);
    }

    private void volume(int d) {
        Store.Data s = phone.store.data;
        s.volume = Math.max(0, Math.min(100, s.volume + d));
        phone.store.touch();
        volShow = 1.4;
        if (ready()) web.eval("window.__phone && (window.__phone.vol = " + s.volume / 100.0 + ", window.__phoneTick())");
    }

    @Override
    public void update(double dt) {
        cooldown = Math.max(0, cooldown - dt);
        volShow = Math.max(0, volShow - dt);
        spin += dt;
    }

    @Override
    public void scroll(double a) {
        step(a < 0);
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        Dir d = Keys.dir(key);
        if (key == Keys.R) reload();
        else if (Keys.confirm(key)) toggle();
        else if (d == Dir.UP || d == Dir.DOWN) step(d == Dir.DOWN);
        else if (d != null) volume(d.dx * 10);
        return true;
    }

    private void reload() {
        if (web != null) web.stop();
        start();
    }

    // Mouse input on the video goes to the page as finger touches, so its own buttons work.
    @Override
    public void press(double x, double y) {
        touching = ready() && y >= VY && y < VY + VH;
        if (touching) web.touch("touchStart", x, y - VY);
    }

    @Override
    public void drag(double x, double y) {
        if (touching) web.touch("touchMove", x, y - VY);
    }

    @Override
    public void release(double x, double y) {
        if (touching) web.touch("touchEnd", x, y - VY);
    }

    @Override
    public void tap(double x, double y) {
        if (touching) return;
        if (!ready()) {
            if (y > 400 && y < 480 && (noBrowser || web == null || web.state != Browser.State.STARTING)) start();
            return;
        }
        if (y < VY + VH) return;
        switch ((int) (x / (Phone.SW / 6.0))) {
            case 0 -> volume(-10);
            case 1 -> volume(10);
            case 2 -> step(false);
            case 3 -> toggle();
            case 4 -> step(true);
            default -> reload();
        }
    }

    @Override
    public void draw(Gfx g) {
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, 0x000000);
        double cx = Phone.SW / 2.0;
        BufferedImage img = web == null ? null : web.frame;
        if (ready() && img != null) {
            g.image(img, 0, VY, Phone.SW, VH);
            if (paused) {
                g.circle(cx, VY + VH / 2.0, 34, 0x90000000);
                g.poly(0xFFFFFF, cx - 10, VY + VH / 2.0 - 16, cx - 10, VY + VH / 2.0 + 16, cx + 18, VY + VH / 2.0);
            }
            controls(g);
        } else if (noBrowser) {
            message(g, "No browser found", "Shorts needs Google Chrome, Microsoft Edge or Brave installed on your computer.", "Check again");
        } else if (web != null && web.state == Browser.State.FAILED) {
            message(g, "Couldn't open Shorts", web.error + " Close any other game that has the phone open and try again.", "Try again");
        } else if (web == null || web.state == Browser.State.OFF) {
            message(g, "Shorts", "Watch YouTube Shorts right here.", "Open");
        } else {
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                g.circle(cx + Math.cos(a) * 18, 330 + Math.sin(a) * 18, 3.5, Gfx.alpha(0xFFFFFF, 0.15 + 0.85 * (((i / 8.0 - spin) % 1 + 1) % 1)));
            }
            g.center("Loading Shorts...", cx, 380, 14, Gfx.SEMI, Theme.DIM);
        }
        if (volShow > 0) {
            g.rrect(cx - 80, 60, 160, 34, 17, 0xD0202024);
            g.rrect(cx - 62, 74, 124, 6, 3, 0x505056);
            if (phone.store.data.volume > 0) g.rrect(cx - 62, 74, 124 * phone.store.data.volume / 100.0, 6, 3, 0xFFFFFF);
        }
    }

    private void message(Gfx g, String title, String text, String button) {
        double cx = Phone.SW / 2.0;
        Phone.drawIcon(g, this, cx - 32, 215, 64);
        g.center(title, cx, 312, 21, Gfx.BOLD, Theme.TEXT);
        g.paragraph(text, cx, 345, 260, 13.5, Theme.DIM, true);
        g.button(button, cx, 440, 160, 44, Theme.RED, 0xFFFFFF);
    }

    private void controls(Gfx g) {
        double y = VY + VH + 27, w = Phone.SW / 6.0;
        int c = 0xFFFFFF;
        for (int i = 0; i < 2; i++) {
            double x = w * (i + 0.5);
            g.poly(c, x - 14, y - 4, x - 9, y - 4, x - 3, y - 9, x - 3, y + 9, x - 9, y + 4, x - 14, y + 4);
            g.line(x + 3, y, x + 11, y, 2.4, c);
            if (i == 1) g.line(x + 7, y - 4, x + 7, y + 4, 2.4, c);
        }
        double x = w * 2.5;
        g.stroke(3, c, x - 9, y + 4, x, y - 5, x + 9, y + 4);
        x = w * 3.5;
        g.circle(x, y, 19, 0xFFFFFF);
        if (paused) g.poly(0x000000, x - 5, y - 8, x - 5, y + 8, x + 9, y);
        else {
            g.rect(x - 7, y - 8, 5, 16, 0x000000);
            g.rect(x + 2, y - 8, 5, 16, 0x000000);
        }
        x = w * 4.5;
        g.stroke(3, c, x - 9, y - 4, x, y + 5, x + 9, y - 4);
        x = w * 5.5;
        g.g.setColor(Gfx.color(c));
        g.g.setStroke(new java.awt.BasicStroke(2.6f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
        g.g.draw(new java.awt.geom.Arc2D.Double(x - 8, y - 8, 16, 16, 40, 290, java.awt.geom.Arc2D.OPEN));
        g.poly(c, x + 2, y - 7, x + 11, y - 9, x + 9, y - 1);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.rect(x, y, s, s, 0xFFFFFF);
        var old = g.g.getTransform();
        g.g.rotate(-0.42, x + s / 2, y + s / 2);
        g.rrect(x + s * .2, y + s * .2, s * .46, s * .32, s * .16, 0xFF0033);
        g.rrect(x + s * .34, y + s * .48, s * .46, s * .32, s * .16, 0xFF0033);
        g.rrect(x + s * .3, y + s * .3, s * .4, s * .4, s * .12, 0xFF0033);
        g.g.setTransform(old);
        g.poly(0xFFFFFF, x + s * .42, y + s * .36, x + s * .42, y + s * .64, x + s * .65, y + s * .5);
    }
}
