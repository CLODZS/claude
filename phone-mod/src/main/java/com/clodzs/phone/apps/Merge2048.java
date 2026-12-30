package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class Merge2048 extends Game {
    private static final double X = 19, Y = 230, CELL = 76;
    private static final int[] COLORS = {0x8A8F98, 0xA9714B, 0xC9CED6, 0xE07A3F, 0xF2C230, 0xE5383B, 0x3D5AF1, 0x2ED8C3, 0x25C05A,
        0x5B3F6B, 0xB14BE0, 0xFF4FA3};
    /** Moving tile: from col,row to col,row, value, 1 when it just merged. */
    private record Slide(int fx, int fy, int tx, int ty, int v, boolean merged) {}

    private final Random rng = new Random();
    private int[][] grid = new int[4][4];
    private List<Slide> slides = new ArrayList<>();
    private double anim = 1;
    private int newX = -1, newY = -1;

    public Merge2048() {
        super("2048", "2048");
    }

    @Override
    protected String help() {
        return "Slide the tiles with arrows, WASD or a swipe. Matching tiles merge.";
    }

    @Override
    protected void reset() {
        grid = new int[4][4];
        spawn();
        spawn();
        settle();
    }

    private void spawn() {
        List<int[]> free = new ArrayList<>();
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) if (grid[y][x] == 0) free.add(new int[]{x, y});
        int[] c = free.get(rng.nextInt(free.size()));
        grid[c[1]][c[0]] = rng.nextInt(10) == 0 ? 2 : 1;
        newX = c[0];
        newY = c[1];
    }

    private void settle() {
        slides = new ArrayList<>();
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) if (grid[y][x] > 0) slides.add(new Slide(x, y, x, y, grid[y][x], false));
        anim = 1;
    }

    @Override
    protected void move(Dir d) {
        int[][] next = new int[4][4];
        List<Slide> out = new ArrayList<>();
        boolean moved = false;
        int gained = 0;
        for (int line = 0; line < 4; line++) {
            int to = 0;
            boolean canMerge = false;
            for (int i = 0; i < 4; i++) {
                int[] from = cell(d, line, i);
                int v = grid[from[1]][from[0]];
                if (v == 0) continue;
                int[] prev = to > 0 ? cell(d, line, to - 1) : null;
                int[] at;
                if (canMerge && next[prev[1]][prev[0]] == v) {
                    at = prev;
                    next[at[1]][at[0]] = v + 1;
                    gained += 1 << v + 1;
                    canMerge = false;
                    out.add(new Slide(from[0], from[1], at[0], at[1], v, true));
                } else {
                    at = cell(d, line, to++);
                    next[at[1]][at[0]] = v;
                    canMerge = true;
                    out.add(new Slide(from[0], from[1], at[0], at[1], v, false));
                }
                moved |= at[0] != from[0] || at[1] != from[1];
            }
        }
        if (!moved) return;
        grid = next;
        slides = out;
        anim = 0;
        score += gained;
        phone.sound(gained > 0 ? Host.Sound.POP : Host.Sound.WHOOSH, gained > 0 ? 1.1 : 1.8);
        spawn();
        if (stuck()) over();
    }

    /** i counts away from the wall the tiles slide towards. */
    private static int[] cell(Dir d, int line, int i) {
        return switch (d) {
            case LEFT -> new int[]{i, line};
            case RIGHT -> new int[]{3 - i, line};
            case UP -> new int[]{line, i};
            case DOWN -> new int[]{line, 3 - i};
        };
    }

    private boolean stuck() {
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
            if (grid[y][x] == 0 || x < 3 && grid[y][x] == grid[y][x + 1] || y < 3 && grid[y][x] == grid[y + 1][x]) return false;
        }
        return true;
    }

    @Override
    protected void tick(double dt) {
        anim = Math.min(1, anim + dt / 0.11);
    }

    @Override
    protected void scene(Gfx g) {
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, 0x17181C);
        g.text("2048", X, 92, 38, Gfx.BOLD, Theme.TEXT);
        chip(g, "SCORE", score, 168);
        chip(g, "BEST", Math.max(score, phone.store.best(id)), 250);
        g.text("Join tiles to reach 2048!", X, 180, 14, Gfx.REGULAR, Theme.DIM);
        g.rrect(X - 6, Y - 6, CELL * 4 + 12, CELL * 4 + 12, 14, 0x2A2C33);
        for (int i = 0; i < 16; i++) g.rrect(X + i % 4 * CELL + 4, Y + i / 4 * CELL + 4, CELL - 8, CELL - 8, 9, 0x383B44);
        if (anim < 1) {
            for (Slide s : slides) tile(g, s.fx + (s.tx - s.fx) * anim, s.fy + (s.ty - s.fy) * anim, s.v, 1);
        } else {
            for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) if (grid[y][x] > 0) tile(g, x, y, grid[y][x], 1);
        }
    }

    private void chip(Gfx g, String label, int v, double x) {
        g.rrect(x, 66, 74, 52, 12, 0x2A2C33);
        g.center(label, x + 37, 81, 10, Gfx.SEMI, Theme.DIM);
        g.center(String.valueOf(v), x + 37, 101, v > 99999 ? 13 : 17, Gfx.BOLD, Theme.TEXT);
    }

    private static void tile(Gfx g, double x, double y, int v, double s) {
        double cx = X + x * CELL + CELL / 2, cy = Y + y * CELL + CELL / 2, r = (CELL - 8) / 2 * s;
        int c = COLORS[(v - 1) % COLORS.length];
        g.rrect(cx - r, cy - r, r * 2, r * 2, 9, Gfx.mix(c, 0, 0.3));
        g.rrect(cx - r, cy - r, r * 2, r * 2 - 5, 9, c);
        String t = String.valueOf(1 << v);
        g.center(t, cx, cy - 2, t.length() < 3 ? 30 : t.length() == 3 ? 25 : t.length() == 4 ? 20 : 16, Gfx.BOLD, v == 3 ? 0x2A2C33 : 0xFFFFFF);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.rect(x, y, s, s, 0x2A2C33);
        int[] v = {1, 5, 7, 11};
        for (int i = 0; i < 4; i++) {
            double bx = x + s * (.09 + i % 2 * .43), by = y + s * (.09 + i / 2 * .43);
            g.rrect(bx, by, s * .39, s * .39, s * .07, COLORS[v[i] - 1]);
            g.center(new String[]{"2", "0", "4", "8"}[i], bx + s * .195, by + s * .195, s * .24, Gfx.BOLD, 0xFFFFFF);
        }
    }
}
