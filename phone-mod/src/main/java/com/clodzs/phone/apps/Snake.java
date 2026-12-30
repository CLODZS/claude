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
    private double wait;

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
        wait += Math.max(0.07, 0.16 - score * 0.002);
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
            body.remove(body.size() - 1);
            return;
        }
        score++;
        phone.sound(Host.Sound.COIN, 1);
        if (body.size() == COLS * ROWS) over();
        else placeFood();
    }

    @Override
    protected void scene(Gfx g) {
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, 0x20301C);
        g.text("Score " + score, X + 4, 76, 20, Gfx.BOLD, Theme.TEXT);
        g.right("Best " + Math.max(score, phone.store.best(id)), X + COLS * C - 4, 76, 14, Gfx.SEMI, 0xB9D3A9);
        for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) {
            g.rect(X + x * C, Y + y * C, C, C, (x + y) % 2 == 0 ? 0x7DB954 : 0x74B04B);
        }
        if (state == State.READY) return;
        double fx = X + food[0] * C, fy = Y + food[1] * C;
        g.rrect(fx + 3, fy + 5, C - 6, C - 7, 4, 0xE02B2B);
        g.rect(fx + 5, fy + 7, 4, 4, 0xFF8080);
        g.rect(fx + C / 2 - 1, fy + 1, 2.5, 5, 0x5A3A22);
        for (int i = body.size() - 1; i >= 0; i--) {
            int[] b = body.get(i);
            double bx = X + b[0] * C, by = Y + b[1] * C;
            g.rrect(bx + 0.5, by + 0.5, C - 1, C - 1, 5, i == 0 ? 0x2F55D4 : i % 2 == 0 ? 0x4B72F0 : 0x4468E3);
            if (i > 0) continue;
            double cx = bx + C / 2 + dir.dx * 4, cy = by + C / 2 + dir.dy * 4;
            for (int s = -1; s <= 1; s += 2) {
                g.circle(cx + dir.dy * 5 * s, cy + dir.dx * 5 * s, 3.4, 0xFFFFFF);
                g.circle(cx + dir.dy * 5 * s + dir.dx, cy + dir.dx * 5 * s + dir.dy, 1.8, 0x101828);
            }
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
