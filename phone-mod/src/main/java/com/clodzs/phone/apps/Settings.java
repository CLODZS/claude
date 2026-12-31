package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import com.clodzs.phone.web.Browser;

public final class Settings extends App {
    private static final String[] SIZES = {"Small", "Medium", "Large"};
    private String browser;

    public Settings() {
        super("settings", "Settings");
    }

    @Override
    public void onOpen() {
        var found = Browser.find(phone.store.data.browserPath);
        browser = found == null ? "Not found" : found.getFileName().toString().replaceAll("(?i)\\.exe$", "");
    }

    @Override
    public void tap(double x, double y) {
        Store.Data d = phone.store.data;
        phone.sound(Host.Sound.TAP, 1.3);
        if (Gfx.in(x, y, 16, 138, Phone.SW - 32, 210)) {
            d.wallpaper = (int) Math.min(2, (x - 16) / ((Phone.SW - 32) / 3.0)) + (y > 243 ? 3 : 0);
            d.photoWallpaper = "";
        } else if (Gfx.in(x, y, 16, 372, Phone.SW - 32, 50)) d.size = (d.size + 1) % 3;
        else if (Gfx.in(x, y, 16, 422, Phone.SW - 32, 50)) {
            // First tap after dragging puts the phone back to its normal places.
            if (d.moved) d.moved = d.leftSide = false;
            else d.leftSide = !d.leftSide;
        }
        else if (Gfx.in(x, y, 16, 472, Phone.SW - 32, 50)) d.sounds = !d.sounds;
        else if (Gfx.in(x, y, 16, 572, Phone.SW - 32, 50)) phone.host.fixKeys();
        phone.store.touch();
    }

    @Override
    public void draw(Gfx g) {
        Store.Data d = phone.store.data;
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, Theme.BG);
        g.text("Settings", 20, 84, 32, Gfx.BOLD, Theme.TEXT);
        g.text("Wallpaper", 24, 122, 13, Gfx.SEMI, Theme.DIM);
        double cw = (Phone.SW - 32) / 3.0;
        for (int i = 0; i < 6; i++) {
            double x = 16 + i % 3 * cw, y = 138 + i / 3 * 105;
            var clip = g.g.getClip();
            g.g.clip(new java.awt.geom.RoundRectangle2D.Double(x + 5, y, cw - 10, 78, 20, 20));
            Phone.wallpaper(g, i, x + 5, y, cw - 10, 78);
            g.g.setClip(clip);
            boolean on = d.wallpaper == i && d.photoWallpaper.isEmpty();
            g.outline(x + 5, y, cw - 10, 78, 10, on ? 3 : 1.2, on ? Theme.BLUE : 0x3A3A3E);
            g.center(Phone.WALLPAPERS[i], x + cw / 2, y + 90, 11.5, Gfx.SEMI, on ? Theme.TEXT : Theme.DIM);
        }
        g.rrect(16, 372, Phone.SW - 32, 250, 16, Theme.CARD);
        row(g, 397, "Phone size", SIZES[d.size]);
        row(g, 447, "Hold phone", d.moved ? "Where I dragged it" : d.leftSide ? "Left hand" : "Right hand");
        row(g, 497, "Game sounds", d.sounds ? "On" : "Off");
        row(g, 547, "Shorts plays with", browser);
        row(g, 597, "Open, hold, note keys", phone.host.keys());
        for (int i = 1; i < 5; i++) g.rect(32, 372 + i * 50, Phone.SW - 48, 1, 0x38383C);
        g.paragraph("Tap the keys to move any that clash with other mods, or pick your own in Options, Controls, Key Binds.", Phone.SW / 2.0, 652, 270, 13, Theme.DIM, true);
    }

    private static void row(Gfx g, double y, String name, String value) {
        g.text(name, 32, y, 15, Gfx.REGULAR, Theme.TEXT);
        g.right(value, Phone.SW - 32, y, 15, Gfx.SEMI, Theme.BLUE);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.vgrad(x, y, s, s, 0, 0x9A9AA2, 0x5C5C64);
        double cx = x + s / 2, cy = y + s / 2;
        var old = g.g.getTransform();
        for (int i = 0; i < 8; i++) {
            g.g.setTransform(old);
            g.g.rotate(i * Math.PI / 4, cx, cy);
            g.rrect(cx - s * .06, cy - s * .36, s * .12, s * .2, s * .025, 0x26262A);
        }
        g.g.setTransform(old);
        g.circle(cx, cy, s * .27, 0x26262A);
        g.circle(cx, cy, s * .13, 0x9A9AA2);
    }
}
