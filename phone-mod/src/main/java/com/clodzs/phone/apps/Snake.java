package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class Snake extends Game {
    private static final int COLS = 15, ROWS = 25;
    private static final double C = 21, X = (Phone.SW - COLS * C) / 2, Y = 104;
    private final Random rng = new Random();
    /** Head first. */
    private final List<int[]> body = new ArrayList<>();
    private final ArrayDeque<Dir> turns = new ArrayDeque<>();
    private Dir dir = Dir.UP;
    private int[] food = {7, 5};
    private double wait, step = 0.16;
    private int[] tail = {7, 18};

    public Snake() {
        super("snake", "Snake");
    }

    @Override
    protected String help() {
        return "Steer with arrows, WASD or a swipe. Eat apples, avoid walls and your own tail.";
    }

    @Override
    protected void reset() {
        body.clear();
        for (int i = 0; i < 4; i++) body.add(new int[]{7, 14 + i});
        turns.clear();
        dir = Dir.UP;
        wait = 0.2;
        tail = new int[]{7, 18};
        placeFood();
    }

    private boolean hits(int x, int y, int upTo) {
        for (int i = 0; i < upTo; i++) if (body.get(i)[0] == x && body.get(i)[1] == y) return true;
        return false;
    }

    private void placeFood() {
        do food = new int[]{rng.nextInt(COLS), rng.nextInt(ROWS)};
        while (hits(food[0], food[1], body.size()));
    }

    @Override
    protected void move(Dir d) {
        // Queue turns so two quick presses between steps both count.
        Dir last = turns.isEmpty() ? dir : turns.peekLast();
        if (d != last && !d.opposite(last) && turns.size() < 2) turns.add(d);
    }

    @Override
    protected void tick(double dt) {
        wait -= dt;
        if (wait > 0) return;
        step = Math.max(0.07, 0.16 - score * 0.002);
        wait += step;
        if (!turns.isEmpty()) dir = turns.poll();
        int nx = body.get(0)[0] + dir.dx, ny = body.get(0)[1] + dir.dy;
        boolean ate = nx == food[0] && ny == food[1];
        // The tail moves out of the way this same step, unless we just grew.
        if (nx < 0 || ny < 0 || nx >= COLS || ny >= ROWS || hits(nx, ny, body.size() - (ate ? 0 : 1))) {
            over();
            return;
        }
        body.add(0, new int[]{nx, ny});
        if (!ate) {
            tail = body.remove(body.size() - 1);
            return;
        }
        tail = body.get(body.size() - 1);
        score++;
        phone.sound(Host.Sound.COIN, 1);
        if (body.size() == COLS * ROWS) over();
        else placeFood();
    }

    @Override
    protected void scene(Gfx g) {
        g.vgrad(-3, -3, Phone.SW + 6, Phone.SH + 6, 0, 0x2B4424, 0x111C0F);
        g.text("Score " + score, X + 4, 76, 20, Gfx.BOLD, Theme.TEXT);
        g.right("Best " + Math.max(score, phone.store.best(id)), X + COLS * C - 4, 76, 14, Gfx.SEMI, 0xB9D3A9);
        double w = COLS * C, h = ROWS * C;
        g.shadow(X, Y + 4, w, h, 10, 20, 0.5);
        g.rrect(X - 5, Y - 5, w + 10, h + 10, 12, 0x3F6B2C);
        g.vgrad(X, Y, w, h, 7, 0x9AD663, 0x74B848);
        for (int y = 0; y < ROWS; y++) for (int x = y % 2; x < COLS; x += 2) g.rect(X + x * C, Y + y * C, C, C, Gfx.alpha(0xFFFFFF, 0.09));
        if (state == State.READY) return;
        double pulse = 1 + 0.06 * Math.sin(System.nanoTime() / 1.6e8);
        double fx = X + (food[0] + 0.5) * C, fy = Y + (food[1] + 0.5) * C, r = 8 * pulse;
        g.oval(fx, fy + 8, 7, 2.6, 0x38000000);
        g.ball(fx, fy + 1, r, 0xE8262B);
        g.line(fx, fy - r + 2, fx + 1.5, fy - r - 2.5, 2, 0x5A3A22);
        g.poly(0x3FA84A, fx + 1.5, fy - r - 0.5, fx + 8, fy - r - 4.5, fx + 6, fy - r + 0.8);

        // Head and tail slide between squares, so the snake glides instead of hopping.
        double t = state == State.PLAYING ? Math.max(0, Math.min(1, 1 - wait / step)) : 1;
        int n = body.size();
        double[] p = new double[(n + 1) * 2];
        for (int i = 0; i < n; i++) {
            p[i * 2] = X + (body.get(i)[0] + 0.5) * C;
            p[i * 2 + 1] = Y + (body.get(i)[1] + 0.5) * C;
        }
        double nx = p[2], ny = p[3], hx = nx + (p[0] - nx) * t, hy = ny + (p[1] - ny) * t;
        p[0] = hx;
        p[1] = hy;
        double lx = p[n * 2 - 2], ly = p[n * 2 - 1];
        p[n * 2] = lx + (X + (tail[0] + 0.5) * C - lx) * (1 - t);
        p[n * 2 + 1] = ly + (Y + (tail[1] + 0.5) * C - ly) * (1 - t);
        var old = g.g.getTransform();
        g.g.translate(0, 3);
        g.stroke(17, 0x30000000, p);
        g.g.setTransform(old);
        g.stroke(17, 0x2342B0, p);
        g.stroke(13, 0x4B72F0, p);
        g.g.translate(-1.2, -1.8);
        g.stroke(4, Gfx.alpha(0xFFFFFF, 0.28), p);
        g.g.setTransform(old);
        g.ball(hx, hy, 10.5, 0x3E63EA);
        double cx = hx + dir.dx * 3.5, cy = hy + dir.dy * 3.5;
        for (int s = -1; s <= 1; s += 2) {
            g.circle(cx + dir.dy * 5 * s, cy + dir.dx * 5 * s, 3.8, 0xFFFFFF);
            g.circle(cx + dir.dy * 5 * s + dir.dx * 1.2, cy + dir.dx * 5 * s + dir.dy * 1.2, 2, 0x101828);
            g.circle(cx + dir.dy * 5 * s + dir.dx - 0.8, cy + dir.dx * 5 * s + dir.dy - 0.8, 0.7, 0xFFFFFF);
        }
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.vgrad(x, y, s, s, 0, 0x9BD770, 0x5E9E3A);
        g.stroke(s * .16, 0x3F62DB, x + s * .2, y + s * .78, x + s * .2, y + s * .5, x + s * .5, y + s * .5, x + s * .5, y + s * .26,
            x + s * .74, y + s * .26);
        g.circle(x + s * .76, y + s * .23, s * .035, 0xFFFFFF);
        g.circle(x + s * .74, y + s * .7, s * .1, 0xE02B2B);
    }
}
