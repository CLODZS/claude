package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.awt.AlphaComposite;
import java.awt.geom.Rectangle2D;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** The viewfinder is simply a hole in the screen: you look through the phone at the real game. */
public final class Camera extends App {
    /** Viewfinder in screen units; the game side crops photos to this. */
    public static final int VX = 0, VY = 54, VW = Phone.SW, VH = 520;
    private double flash, lastX, lastY;
    private boolean selfie, busy;

    public Camera() {
        super("camera", "Camera");
    }

    @Override
    public void onPause() {
        phone.host.selfie(false);
    }

    @Override
    public void onResume() {
        phone.host.selfie(selfie);
    }

    @Override
    public void onOpen() {
        selfie = false;
    }

    @Override
    public int fps() {
        return 60;
    }

    @Override
    public void update(double dt) {
        flash = Math.max(0, flash - dt * 3);
    }

    private void shoot() {
        if (busy) return;
        busy = true;
        phone.sound(Host.Sound.SHUTTER, 1);
        String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")) + ".png";
        Path file = phone.store.dir.resolve("photos").resolve(name);
        phone.host.takePhoto(file, () -> phone.run(() -> {
            busy = false;
            flash = 1;
            ((Photos) phone.app("photos")).refresh();
        }));
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        if (Keys.confirm(key)) shoot();
        return true;
    }

    @Override
    public void press(double x, double y) {
        lastX = x;
        lastY = y;
    }

    @Override
    public void drag(double x, double y) {
        phone.host.look(lastX - x, lastY - y);
        lastX = x;
        lastY = y;
    }

    @Override
    public void tap(double x, double y) {
        if (y < VY + VH) return;
        if (Math.abs(x - Phone.SW / 2.0) < 45) shoot();
        else if (x < 100) phone.open("photos");
        else if (x > Phone.SW - 100) {
            selfie = !selfie;
            phone.host.selfie(selfie);
        }
    }

    @Override
    public void draw(Gfx g) {
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, 0x000000);
        var old = g.g.getComposite();
        g.g.setComposite(AlphaComposite.Clear);
        g.g.fill(new Rectangle2D.Double(-3, VY, VW + 6, VH));
        g.g.setComposite(old);
        for (int i = 1; i < 3; i++) {
            g.rect(VW * i / 3.0, VY, 1, VH, 0x38FFFFFF);
            g.rect(0, VY + VH * i / 3.0, VW, 1, 0x38FFFFFF);
        }
        if (flash > 0) g.rect(-3, VY, VW + 6, VH, Gfx.alpha(0xFFFFFF, flash));
        g.center("Drag to look around", Phone.SW / 2.0, VY + VH + 18, 11.5, Gfx.REGULAR, Theme.DIM);
        double y = VY + VH + 78, cx = Phone.SW / 2.0;
        g.ring(cx, y, 35, 4, 0xFFFFFF);
        g.circle(cx, y, 28, busy ? 0xB0B0B5 : 0xFFFFFF);
        var last = ((Photos) phone.app("photos")).latest();
        if (last != null) g.cover(last, 34, y - 24, 48, 48, 12);
        else g.rrect(34, y - 24, 48, 48, 12, Theme.CARD2);
        double fx = Phone.SW - 58;
        g.circle(fx, y, 24, selfie ? 0xFFFFFF : Theme.CARD2);
        int c = selfie ? 0x000000 : 0xFFFFFF;
        g.stroke(2.4, c, fx - 10, y + 2, fx - 10, y - 5, fx + 8, y - 5);
        g.stroke(2.4, c, fx + 4, y - 9, fx + 8, y - 5, fx + 4, y - 1);
        g.stroke(2.4, c, fx + 10, y - 1, fx + 10, y + 6, fx - 8, y + 6);
        g.stroke(2.4, c, fx - 4, y + 2, fx - 8, y + 6, fx - 4, y + 10);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.vgrad(x, y, s, s, 0, 0xF2F2F5, 0xC4C5CC);
        g.rrect(x + s * .34, y + s * .23, s * .32, s * .16, s * .05, 0x2B2B30);
        g.rrect(x + s * .16, y + s * .32, s * .68, s * .45, s * .09, 0x2B2B30);
        g.circle(x + s * .5, y + s * .54, s * .16, 0xE8E8EC);
        g.circle(x + s * .5, y + s * .54, s * .12, 0x2F6FB5);
        g.circle(x + s * .46, y + s * .5, s * .035, 0xFFFFFF);
        g.circle(x + s * .74, y + s * .41, s * .03, Theme.YELLOW);
    }
}
