package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.time.LocalTime;

/** World clock, timer and stopwatch. Timers keep running while the phone is away. */
public final class Clock extends App {
    private static final String[] TABS = {"Clock", "Timer", "Stopwatch"};
    private static final int[] PRESETS = {60, 180, 300, 600, 1200, 3600};
    private int tab;
    private int set = 300;
    private long timerEnd, timerLeft;
    private long watchStart, watchTotal;

    public Clock() {
        super("clock", "Clock");
    }

    private static long now() {
        return System.nanoTime() / 1_000_000;
    }

    /** Runs on every phone frame, even when the app is closed. */
    public void tick() {
        if (timerEnd != 0 && now() >= timerEnd) {
            timerEnd = 0;
            phone.alert("Timer", "Your " + span(set * 1000L) + " timer is done.");
        }
    }

    private static String span(long ms) {
        long s = (ms + 999) / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    private long watch() {
        return watchTotal + (watchStart != 0 ? now() - watchStart : 0);
    }

    private void main() {
        phone.sound(Host.Sound.TAP, 1.2);
        if (tab == 1) {
            if (timerEnd != 0) {
                timerLeft = timerEnd - now();
                timerEnd = 0;
            } else {
                timerEnd = now() + (timerLeft > 0 ? timerLeft : set * 1000L);
                timerLeft = 0;
            }
        } else if (tab == 2) {
            if (watchStart != 0) {
                watchTotal = watch();
                watchStart = 0;
            } else watchStart = now();
        }
    }

    @Override
    public void tap(double x, double y) {
        if (y > Phone.BOTTOM - 60) {
            tab = (int) Math.min(2, x / (Phone.SW / 3.0));
            return;
        }
        if (tab == 0) return;
        if (Gfx.in(x, y, 180, 400, 150, 60)) main();
        else if (Gfx.in(x, y, 10, 400, 150, 60)) {
            if (tab == 1) timerEnd = timerLeft = 0;
            else watchStart = watchTotal = 0;
        } else if (tab == 1 && timerEnd == 0 && y > 490 && y < 610) {
            set = PRESETS[(int) Math.min(2, x / (Phone.SW / 3.0)) + (y > 550 ? 3 : 0)];
            timerLeft = 0;
        }
    }

    @Override
    public void scroll(double a) {
        if (tab == 1 && timerEnd == 0) {
            set = (int) Math.max(10, Math.min(5 * 3600, set + a * (set >= 600 ? 60 : 10)));
            timerLeft = 0;
        }
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        Dir d = Keys.dir(key);
        if (d != null) tab = Math.floorMod(tab + d.dx, 3);
        else if (Keys.confirm(key)) main();
        return true;
    }

    @Override
    public void draw(Gfx g) {
        double cx = Phone.SW / 2.0;
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, Theme.BG);
        g.text(TABS[tab], 20, 84, 32, Gfx.BOLD, Theme.TEXT);
        if (tab == 0) {
            LocalTime t = LocalTime.now();
            face(g, cx, 235, 95, t.getHour() * 60 + t.getMinute(), t.getSecond());
            g.center("Real life", cx, 350, 14, Gfx.SEMI, Theme.DIM);
            Host.Info i = phone.host.info();
            if (i.inWorld()) {
                face(g, cx, 470, 80, i.minuteOfDay(), -1);
                boolean sleep = i.minuteOfDay() >= 18 * 60 + 33 || i.minuteOfDay() < 5 * 60 + 27;
                g.center(String.format("Minecraft, day %d, %d:%02d", i.day(), i.minuteOfDay() / 60, i.minuteOfDay() % 60), cx, 575, 15, Gfx.SEMI, Theme.TEXT);
                g.center(sleep ? "You can sleep now" : "Too early to sleep", cx, 600, 13, Gfx.REGULAR, sleep ? Theme.GREEN : Theme.DIM);
            }
        } else {
            boolean timer = tab == 1, on = timer ? timerEnd != 0 : watchStart != 0;
            long ms = timer ? (timerEnd != 0 ? timerEnd - now() : timerLeft > 0 ? timerLeft : set * 1000L) : watch();
            double part = timer ? ms / (set * 1000.0) : ms % 60000 / 60000.0;
            g.ring(cx, 250, 108, 9, Theme.CARD2);
            g.g.setColor(Gfx.color(Theme.ORANGE));
            g.g.setStroke(new java.awt.BasicStroke(9, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.g.draw(new java.awt.geom.Arc2D.Double(cx - 108, 142, 216, 216, 90, -360 * Math.min(1, part), java.awt.geom.Arc2D.OPEN));
            g.center(timer ? span(ms) : String.format("%d:%02d.%d", ms / 60000, ms / 1000 % 60, ms / 100 % 10), cx, 250, 44, Gfx.SEMI, Theme.TEXT);
            g.button("Reset", 85, 430, 130, 46, Theme.CARD2, Theme.TEXT);
            g.button(on ? "Pause" : "Start", 255, 430, 130, 46, on ? 0x4A2E08 : 0x0F3D1C, on ? Theme.ORANGE : Theme.GREEN);
            if (timer && !on) {
                for (int i = 0; i < 6; i++) g.button(span(PRESETS[i] * 1000L), Phone.SW / 3.0 * (i % 3 + 0.5), 520 + i / 3 * 58, 98, 42,
                    set == PRESETS[i] ? Theme.ORANGE : Theme.CARD, set == PRESETS[i] ? 0x000000 : Theme.TEXT);
                g.center("Scroll to fine-tune", cx, 624, 12, Gfx.REGULAR, Theme.DIM);
            }
        }
        for (int i = 0; i < 3; i++) g.center(TABS[i], Phone.SW / 3.0 * (i + 0.5), Phone.BOTTOM - 26, 14, Gfx.SEMI, i == tab ? Theme.ORANGE : Theme.DIM);
    }

    @Override
    public int fps() {
        return tab == 0 ? 10 : 30;
    }

    private static void face(Gfx g, double cx, double cy, double r, int minutes, int seconds) {
        g.circle(cx, cy, r, 0xF4F4F6);
        for (int i = 1; i <= 12; i++) {
            double a = i * Math.PI / 6;
            g.center(String.valueOf(i), cx + Math.sin(a) * r * .82, cy - Math.cos(a) * r * .82, r * .17, Gfx.SEMI, 0x1C1C1E);
        }
        hand(g, cx, cy, minutes / 720.0, r * .48, r * .06, 0x1C1C1E);
        hand(g, cx, cy, minutes % 60 / 60.0, r * .72, r * .045, 0x1C1C1E);
        if (seconds >= 0) hand(g, cx, cy, seconds / 60.0, r * .78, r * .02, Theme.ORANGE);
        g.circle(cx, cy, r * .045, Theme.ORANGE);
    }

    private static void hand(Gfx g, double cx, double cy, double turn, double len, double w, int c) {
        double a = turn * Math.PI * 2;
        g.line(cx, cy, cx + Math.sin(a) * len, cy - Math.cos(a) * len, w, c);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.rect(x, y, s, s, 0x111113);
        face(g, x + s / 2, y + s / 2, s * .4, 10 * 60 + 9, 35);
    }
}
