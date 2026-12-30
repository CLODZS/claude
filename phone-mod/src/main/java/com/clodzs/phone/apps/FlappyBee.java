package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class FlappyBee extends Game {
    private static final double BX = 100, FLOOR = Phone.SH - 90, HOLE = 158, PIPE = 58;
    private final Random rng = new Random();
    /** x, gap centre, 1 once passed. */
    private final List<double[]> pipes = new ArrayList<>();
    private double y = 330, vy, time, travel;

    public FlappyBee() {
        super("flappy", "Flappy Bee");
    }

    @Override
    protected String help() {
        return "Click or press Space to flap. Fly between the logs.";
    }

    @Override
    protected void reset() {
        pipes.clear();
        y = 330;
        vy = -330;
        for (int i = 0; i < 3; i++) pipes.add(new double[]{430 + i * 205, gap(), 0});
    }

    private double gap() {
        return 160 + rng.nextDouble() * (FLOOR - 320);
    }

    @Override
    protected void move(Dir d) {
        if (d == Dir.UP) action();
    }

    @Override
    public void swipe(Dir d) {}

    @Override
    protected void action() {
        vy = -370;
        phone.sound(Host.Sound.JUMP, 1.5);
    }

    @Override
    protected void tick(double dt) {
        time += dt;
        double v = 135 + Math.min(60, score * 1.5);
        travel += v * dt;
        vy += 1150 * dt;
        y += vy * dt;
        for (double[] p : pipes) {
            p[0] -= v * dt;
            if (p[2] == 0 && p[0] + PIPE < BX) {
                p[2] = 1;
                score++;
                phone.sound(Host.Sound.COIN, 1.5);
            }
            if (p[0] < -PIPE) {
                p[0] += 205 * 3;
                p[1] = gap();
                p[2] = 0;
            }
            boolean inX = BX + 13 > p[0] && BX - 13 < p[0] + PIPE;
            if (inX && (y - 11 < p[1] - HOLE / 2 || y + 11 > p[1] + HOLE / 2)) {
                over();
                return;
            }
        }
        if (y > FLOOR - 12 || y < -40) over();
    }

    @Override
    protected void scene(Gfx g) {
        g.vgrad(-3, -3, Phone.SW + 6, Phone.SH + 6, 0, 0x6EC1F2, 0xD8F1FB);
        for (int i = 0; i < 4; i++) {
            double cx = Math.floorMod((long) (i * 150 - travel * 0.25), 600) - 100;
            double cy = 110 + i * 63 % 170;
            g.rrect(cx, cy, 86, 22, 4, 0xCCFFFFFF);
            g.rrect(cx + 18, cy - 14, 44, 22, 4, 0xCCFFFFFF);
        }
        for (double[] p : pipes) {
            log(g, p[0], -10, p[1] - HOLE / 2 + 10);
            log(g, p[0], p[1] + HOLE / 2, FLOOR - p[1] - HOLE / 2);
        }
        g.rect(-3, FLOOR, Phone.SW + 6, 100, 0x8A5A34);
        g.rect(-3, FLOOR, Phone.SW + 6, 14, 0x6DB34A);
        for (int i = 0; i < 24; i++) g.rect(i * 18 - travel % 18, FLOOR + 14, 9, 5, 0x5A9A3C);
        bee(g, BX, y, 1, Math.max(-0.45, Math.min(1.1, vy / 700)), time);
        if (state == State.PLAYING) {
            g.center(String.valueOf(score), Phone.SW / 2.0 + 1.5, 91.5, 44, Gfx.BOLD, 0x60000000);
            g.center(String.valueOf(score), Phone.SW / 2.0, 90, 44, Gfx.BOLD, 0xFFFFFF);
        }
    }

    private static void log(Gfx g, double x, double y, double h) {
        g.rect(x, y, PIPE, h, 0x6B4A2B);
        g.rect(x + 6, y, 9, h, 0x7F5A36);
        g.rect(x + 40, y, 7, h, 0x563A20);
        g.rect(x - 4, y < 0 ? y + h - 18 : y, PIPE + 8, 18, 0xB8905A);
        g.rect(x + 6, (y < 0 ? y + h - 18 : y) + 5, PIPE - 12, 8, 0x9A7444);
    }

    private static void bee(Gfx g, double x, double y, double s, double angle, double time) {
        var old = g.g.getTransform();
        g.g.translate(x, y);
        g.g.rotate(angle);
        g.g.scale(s, s);
        g.g.translate(-1, 0);
        double wing = Math.sin(time * 40) * 6;
        g.rrect(-17, -12, 34, 24, 4, 0xF5B921);
        g.rect(-9, -12, 6, 24, 0x3A2517);
        g.rect(2, -12, 5, 24, 0x3A2517);
        g.rect(-21, -3, 5, 5, 0x3A2517);
        g.rect(11, -5, 5, 7, 0x20140C);
        g.rect(13, -5, 2.5, 3, 0xFFFFFF);
        g.poly(0xD0E8F6FF, -6, -11, 6, -11, 1, -25 - wing, -13, -23 - wing);
        g.g.setTransform(old);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.vgrad(x, y, s, s, 0, 0x6EC1F2, 0xC9ECFA);
        g.rect(x, y + s * .84, s, s * .16, 0x6DB34A);
        bee(g, x + s * .5, y + s * .5, s / 50, -0.15, 0.1);
    }
}
