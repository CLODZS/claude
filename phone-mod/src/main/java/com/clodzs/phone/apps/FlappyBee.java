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
        g.gradient(new java.awt.geom.Rectangle2D.Double(-3, -3, Phone.SW + 6, Phone.SH + 6), 0, 0, 0, FLOOR, 0x2F8FE0, 0x8FD0F5, 0xFDF3D3);
        g.glow(270, 130, 130, 0xFFF3B8, 0.8);
        g.circle(270, 130, 26, 0xFFFBE6);
        for (int i = 0; i < 5; i++) {
            double cx = Math.floorMod((long) (i * 137 - travel * 0.22), 620L) - 130, cy = 100 + i * 67 % 210, k = 0.8 + i % 3 * 0.25;
            g.oval(cx + 40 * k, cy + 10 * k, 58 * k, 15 * k, 0x90FFFFFF);
            g.circle(cx + 22 * k, cy, 19 * k, 0xD8FFFFFF);
            g.circle(cx + 48 * k, cy - 8 * k, 25 * k, 0xE8FFFFFF);
            g.circle(cx + 74 * k, cy + 2 * k, 17 * k, 0xD8FFFFFF);
        }
        for (int l = 0; l < 3; l++) {
            double[] p = new double[62 * 2 + 4];
            for (int i = 0; i < 62; i++) {
                double wx = i * 6 + travel * (0.12 + l * 0.16);
                p[i * 2] = i * 6 - 6;
                p[i * 2 + 1] = FLOOR - 118 + l * 38 - Math.sin(wx * 0.013 + l * 2) * 24 - Math.sin(wx * 0.031 + l) * 9;
            }
            p[124] = 366;
            p[126] = -6;
            p[125] = p[127] = FLOOR + 2;
            int c = new int[]{0x9FCFA8, 0x73B57A, 0x4C9A57}[l];
            g.polyGrad(0, FLOOR - 130 + l * 38, 0, FLOOR, c, Gfx.mix(c, 0xFFFFFF, 0.25), p);
        }
        for (double[] p : pipes) {
            log(g, p[0], -10, p[1] - HOLE / 2 + 10);
            log(g, p[0], p[1] + HOLE / 2, FLOOR - p[1] - HOLE / 2);
        }
        g.vgrad(-3, FLOOR, Phone.SW + 6, 100, 0, 0xA9713F, 0x5E3B1F);
        for (int i = 0; i < 40; i++) {
            double bx = Math.floorMod((long) (i * 53 - travel), 380L) - 15;
            g.rrect(bx, FLOOR + 24 + i * 37 % 56, 6 + i % 3 * 3, 4, 2, i % 2 == 0 ? 0x7C4F2A : 0xBE8650);
        }
        g.vgrad(-3, FLOOR, Phone.SW + 6, 15, 0, 0x9BE05F, 0x55A038);
        for (int i = 0; i < 34; i++) {
            double bx = i * 12 - travel % 12;
            g.poly(0x55A038, bx, FLOOR + 14, bx + 9, FLOOR + 14, bx + 4.5, FLOOR + 21);
            g.poly(0x9BE05F, bx + 2, FLOOR + 1, bx + 7, FLOOR + 1, bx + 6, FLOOR - 5);
        }
        bee(g, BX, y, 1, Math.max(-0.45, Math.min(1.1, vy / 700)), time);
        if (state == State.PLAYING) {
            g.center(String.valueOf(score), Phone.SW / 2.0 + 1.5, 91.5, 44, Gfx.BOLD, 0x60000000);
            g.center(String.valueOf(score), Phone.SW / 2.0, 90, 44, Gfx.BOLD, 0xFFFFFF);
        }
    }

    private static void log(Gfx g, double x, double y, double h) {
        java.awt.geom.Rectangle2D.Double body = new java.awt.geom.Rectangle2D.Double(x, y, PIPE, h);
        g.gradient(body, x, 0, x + PIPE, 0, 0x4A2F18, 0x9A6B3E, 0x7A5230, 0x3B2512);
        for (int i = 0; i < 5; i++) g.rect(x + 7 + i * 10.5, y, 1.6, h, Gfx.alpha(0x2A1809, 0.45));
        double cy = y < 0 ? y + h - 20 : y;
        g.rect(x, y < 0 ? cy - 5 : cy + 20, PIPE, 5, 0x40000000);
        java.awt.Shape cap = new java.awt.geom.RoundRectangle2D.Double(x - 5, cy, PIPE + 10, 20, 7, 7);
        g.gradient(cap, x - 5, 0, x + PIPE + 5, 0, 0x9C7139, 0xF0CE93, 0xC99C5E, 0x7F5829);
        g.outline(x + 6, cy + 5, PIPE - 12, 10, 5, 1.4, Gfx.alpha(0x6B451D, 0.6));
        g.outline(x + 16, cy + 8, PIPE - 32, 4, 2, 1.2, Gfx.alpha(0x6B451D, 0.6));
    }

    private static void bee(Gfx g, double x, double y, double s, double angle, double time) {
        var old = g.g.getTransform();
        g.g.translate(x, y);
        g.g.rotate(angle);
        g.g.scale(s, s);
        g.g.translate(-1, 0);
        double wing = Math.sin(time * 40) * 6;
        g.poly(0x2C1A0E, -16, -4, -24, 0, -16, 4);
        g.poly(0x90D5ECFA, -2, -10, 10, -10, 6, -24 - wing * 0.7, -6, -23 - wing * 0.7);
        g.vgrad(-17, -12, 34, 24, 8, 0xFFDC5E, 0xE59A0C);
        g.vgrad(-10, -12, 6.5, 24, 1, 0x4F331F, 0x24140A);
        g.vgrad(1, -12, 6, 24, 1, 0x4F331F, 0x24140A);
        g.rrect(-13, -10.5, 26, 4, 2, Gfx.alpha(0xFFFFFF, 0.35));
        g.circle(12, -2, 4.6, 0xFFFFFF);
        g.circle(13.2, -1.8, 2.7, 0x1B1009);
        g.circle(14, -3, 1, 0xFFFFFF);
        g.circle(10, 5, 2.2, 0xF58A6B);
        g.stroke(1.6, 0x24140A, 11, -11, 14, -17, 18, -18);
        g.polyGrad(0, -26, 0, -10, 0xF5FFFFFF, 0xA0BFE3F7, -8, -10, 5, -10, 1, -26 - wing, -14, -24 - wing);
        g.g.setTransform(old);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.vgrad(x, y, s, s, 0, 0x6EC1F2, 0xC9ECFA);
        g.rect(x, y + s * .84, s, s * .16, 0x6DB34A);
        bee(g, x + s * .5, y + s * .5, s / 50, -0.15, 0.1);
    }
}
