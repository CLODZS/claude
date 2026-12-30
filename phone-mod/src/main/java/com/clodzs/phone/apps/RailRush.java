package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Three-lane endless runner. The player stays at z = 0 and the world slides towards them; one unit is roughly a block.
 */
public final class RailRush extends Game {
    private enum Kind { TRAIN, LOW, HIGH, COIN, MAGNET, DOUBLE, SHIELD }

    private static final double ROOF = 2.1, RAMP = 4.5, GRAVITY = 30, JUMP = 10.4, VIEW = 95, GAP = 21;
    private static final double CAM_BACK = 4.6, FOCAL = 390, HORIZON = 262, CAM_H = 3.75;
    private static final int[] TRAINS = {0x2E86DE, 0xE74C3C, 0x27AE60, 0x8E44AD, 0xF39C12};
    private static final int FOG = 0xFFC79A;

    private static final class Obj {
        Kind kind;
        int lane, color;
        double z, y, len;
        boolean ramp, moving, gone;
    }

    private final Random rng = new Random();
    private final List<Obj> objs = new ArrayList<>();
    private double speed, dist, nextChunk, x, y, vy, roll, clock, camX, camY;
    private int lane, coins, prevLane;
    private double stumble, magnet, dbl, shield, points, flash;
    private boolean lastHadTrain;
    private int freeLane;

    public RailRush() {
        super("railrush", "Rail Rush");
    }

    @Override
    protected String help() {
        return "Left and right to switch rails, up to jump, down to roll. Arrow keys, WASD or swipe.";
    }

    @Override
    protected void reset() {
        objs.clear();
        speed = 13;
        dist = points = 0;
        nextChunk = 32;
        x = y = vy = roll = camX = camY = 0;
        lane = prevLane = coins = 0;
        stumble = magnet = dbl = shield = flash = 0;
        lastHadTrain = false;
        freeLane = 0;
        fill();
    }

    // --- level generation ---

    private Obj add(Kind k, int lane, double z) {
        Obj o = new Obj();
        o.kind = k;
        o.lane = lane;
        o.z = z;
        objs.add(o);
        return o;
    }

    private void coinRow(int lane, double z, int n, double y) {
        for (int i = 0; i < n; i++) add(Kind.COIN, lane, z + i * 1.7).y = y;
    }

    /** Every row keeps one lane (the "free" lane) you can always survive in, at most one step from the previous one. */
    private void fill() {
        while (nextChunk < VIEW) {
            double z = nextChunk;
            int free = Math.max(-1, Math.min(1, freeLane + rng.nextInt(3) - 1));
            boolean train = false;
            for (int l = -1; l <= 1; l++) {
                double r = rng.nextDouble();
                if (l == free) {
                    if (dist > 60 && r < 0.45) {
                        Obj o = add(rng.nextBoolean() ? Kind.LOW : Kind.HIGH, l, z + 5);
                        // Coins trace the way over or under the barrier.
                        if (o.kind == Kind.LOW) for (int i = -2; i <= 2; i++) add(Kind.COIN, l, z + 5 + i * 1.5).y = 1.9 - i * i * 0.28;
                        else coinRow(l, z + 2, 4, 0.5);
                    } else coinRow(l, z, 6, 0.5);
                } else if (r < 0.62) {
                    Obj o = add(Kind.TRAIN, l, z);
                    o.len = 11 + rng.nextInt(2) * 4;
                    o.color = TRAINS[rng.nextInt(TRAINS.length)];
                    o.ramp = rng.nextDouble() < 0.4;
                    if (o.ramp) coinRow(l, z + RAMP + 0.8, 4, ROOF + 0.5);
                    else o.moving = !lastHadTrain && dist > 250 && rng.nextDouble() < 0.4;
                    train = true;
                } else if (r < 0.9) {
                    add(rng.nextBoolean() ? Kind.LOW : Kind.HIGH, l, z + 5);
                }
            }
            if (rng.nextDouble() < 0.13) {
                Kind[] p = {Kind.MAGNET, Kind.DOUBLE, Kind.SHIELD};
                add(p[rng.nextInt(3)], free, z + 13).y = 0.8;
            }
            lastHadTrain = train;
            freeLane = free;
            nextChunk += GAP + (speed - 13) * 0.9;
        }
    }

    // --- controls ---

    @Override
    protected void move(Dir d) {
        switch (d) {
            case LEFT, RIGHT -> {
                int to = lane + d.dx;
                if (to < -1 || to > 1) return;
                prevLane = lane;
                lane = to;
                phone.sound(Host.Sound.WHOOSH, 1.6);
            }
            case UP -> {
                if (y <= ground() + 0.05) {
                    vy = JUMP;
                    roll = 0;
                    phone.sound(Host.Sound.JUMP, 1);
                }
            }
            case DOWN -> {
                if (y > ground() + 0.05) vy = -16;
                roll = 0.62;
            }
        }
    }

    @Override
    protected void action() {}

    // --- simulation ---

    /** Height of whatever is under the player's feet. */
    private double ground() {
        double h = 0;
        for (Obj o : objs) {
            if (o.kind != Kind.TRAIN || Math.abs(x - o.lane) > 0.62) continue;
            if (o.z > 0.35 || o.z + o.len < -0.35) continue;
            if (o.ramp && -o.z < RAMP) h = Math.max(h, ROOF * Math.max(0, Math.min(1, (0.35 - o.z) / RAMP)));
            else if (y > ROOF - 0.55) h = Math.max(h, ROOF);
        }
        return h;
    }

    @Override
    protected void tick(double dt) {
        // Small steps keep collisions honest at top speed.
        int n = (int) Math.ceil(speed * dt / 0.25);
        for (int i = 0; i < n && state == State.PLAYING; i++) sub(dt / n);
        objs.removeIf(o -> o.gone || o.z + o.len < -8);
        fill();
    }

    private void sub(double dt) {
        clock += dt;
        speed = Math.min(29, speed + dt * 0.16);
        double step = speed * dt;
        dist += step;
        nextChunk -= step;
        points += step * (dbl > 0 ? 2 : 1);
        score = (int) points + coins * 5;
        roll = Math.max(0, roll - dt);
        stumble = Math.max(0, stumble - dt);
        magnet = Math.max(0, magnet - dt);
        dbl = Math.max(0, dbl - dt);
        flash = Math.max(0, flash - dt);
        x += Math.max(-9 * dt, Math.min(9 * dt, lane - x));
        for (Obj o : objs) o.z -= step + (o.moving && o.z < 48 ? 6 * dt : 0);

        double floor = ground();
        vy -= GRAVITY * dt;
        y += vy * dt;
        if (y <= floor) {
            y = floor;
            vy = 0;
        }
        camX += (x * 0.72 - camX) * Math.min(1, dt * 12);
        camY += (y * 0.75 - camY) * Math.min(1, dt * 7);

        for (Obj o : objs) {
            if (o.gone) continue;
            double dx = Math.abs(x - o.lane);
            switch (o.kind) {
                case COIN, MAGNET, DOUBLE, SHIELD -> {
                    boolean pull = o.kind == Kind.COIN && magnet > 0 && o.z < 7 && o.z > -1;
                    if (pull || dx < 0.55 && Math.abs(o.z) < 0.6 && Math.abs(o.y - y - 0.6) < 1.1) collect(o);
                }
                case LOW -> {
                    if (dx < 0.6 && Math.abs(o.z) < 0.3 && y < 0.75) crash(o);
                }
                case HIGH -> {
                    if (dx < 0.6 && Math.abs(o.z) < 0.3 && roll <= 0 && y < 2.0) crash(o);
                }
                case TRAIN -> {
                    if (dx > 0.72 || o.z > 0.3 || o.z + o.len < -0.3 || y > ROOF - 0.5) break;
                    if (o.ramp && -o.z < RAMP) {
                        // Ramps are always climbable from the front; only the side of a tall part blocks you.
                        if (y >= ground() - 0.6) break;
                    }
                    if (lane == o.lane && Math.abs(x - lane) > 0.15 && o.z < -0.6) bounce();
                    else if (dx < 0.6) crash(o);
                }
            }
            if (state != State.PLAYING) return;
        }
    }

    /** Ran into the side of a train: get knocked back, and only lose on the second hit in a row. */
    private void bounce() {
        if (stumble > 0) {
            if (shield > 0) useShield();
            else {
                over();
                return;
            }
        }
        lane = prevLane;
        stumble = 3;
        phone.sound(Host.Sound.CRASH, 1.6);
    }

    private void useShield() {
        shield = 0;
        flash = 0.5;
        phone.sound(Host.Sound.CRASH, 1.3);
    }

    private void crash(Obj o) {
        if (shield > 0) {
            useShield();
            // Clear the way so one shield means one real second chance.
            for (Obj q : objs) if (q.kind != Kind.COIN && q.z < 12) q.gone = true;
            return;
        }
        phone.store.data.coins += coins;
        phone.store.touch();
        over();
    }

    private void collect(Obj o) {
        o.gone = true;
        switch (o.kind) {
            case COIN -> {
                coins += dbl > 0 ? 2 : 1;
                phone.sound(Host.Sound.COIN, 1.2 + (coins % 8) * 0.06);
                return;
            }
            case MAGNET -> magnet = 9;
            case DOUBLE -> dbl = 10;
            default -> shield = 1;
        }
        phone.sound(Host.Sound.POP, 1);
    }

    // --- drawing ---

    private double scale(double z) {
        return FOCAL / (z + CAM_BACK);
    }

    private double px(double wx, double z) {
        return Phone.SW / 2.0 + (wx * 1.55 - camX * 1.55) * scale(z);
    }

    private double py(double wy, double z) {
        return HORIZON + (CAM_H + camY - wy) * scale(z);
    }

    private static int fog(int c, double z) {
        return Gfx.mix(c, FOG, Math.pow(Math.max(0, z) / VIEW, 1.5));
    }

    private void quad(Gfx g, int c, double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2,
                      double z2, double x3, double y3, double z3) {
        g.poly(c, px(x0, z0), py(y0, z0), px(x1, z1), py(y1, z1), px(x2, z2), py(y2, z2), px(x3, z3), py(y3, z3));
    }

    private static final double NEAR = -3.2;

    /** Box from z0 to z1. Only the faces the camera can see are drawn. */
    private void box(Gfx g, double x0, double x1, double y0, double y1, double z0, double z1, int c) {
        z0 = Math.max(NEAR, z0);
        if (z1 <= z0) return;
        double cam = camX;
        if (cam < x0) side(g, x0, y0, y1, z0, z1, c);
        if (cam > x1) side(g, x1, y0, y1, z0, z1, c);
        if (CAM_H + camY > y1) {
            int near = fog(Gfx.mix(c, 0xFFFFFF, 0.38), z0), far = fog(Gfx.mix(c, 0xFFFFFF, 0.22), z1);
            fade(g, px(x0, z0), py(y1, z0), px(x0, z1), py(y1, z1), near, far, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
        }
        if (z0 > NEAR) {
            fade(g, 0, py(y1, z0), 0, py(y0, z0), fog(Gfx.mix(c, 0xFFFFFF, 0.14), z0), fog(Gfx.mix(c, 0, 0.16), z0), x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        }
    }

    private void side(Gfx g, double x, double y0, double y1, double z0, double z1, int c) {
        fade(g, 0, py(y1, z0), 0, py(y0, z0), fog(Gfx.mix(c, 0, 0.20), (z0 + z1) / 2), fog(Gfx.mix(c, 0, 0.46), (z0 + z1) / 2),
            x, y0, z0, x, y1, z0, x, y1, z1, x, y0, z1);
    }

    /** Quad with a screen-space colour fade; tiny far ones are drawn flat to save time. */
    private void fade(Gfx g, double sx0, double sy0, double sx1, double sy1, int from, int to, double... q) {
        double[] p = new double[8];
        for (int i = 0; i < 4; i++) {
            p[i * 2] = px(q[i * 3], q[i * 3 + 2]);
            p[i * 2 + 1] = py(q[i * 3 + 1], q[i * 3 + 2]);
        }
        if (Math.abs(sy1 - sy0) + Math.abs(sx1 - sx0) < 14) g.poly(Gfx.mix(from, to, 0.5), p);
        else g.polyGrad(sx0, sy0, sx1, sy1, from, to, p);
    }

    /** Dark patch on the ground that anchors things to it. */
    private void contact(Gfx g, double x0, double x1, double z0, double z1) {
        z0 = Math.max(NEAR, z0);
        if (z1 > z0) quad(g, Gfx.alpha(0x1A0F0A, 0.38 * Math.max(0, 1 - z0 / 55)), x0, 0.01, z0, x1, 0.01, z0, x1, 0.01, z1, x0, 0.01, z1);
    }

    @Override
    protected void scene(Gfx g) {
        double w = Phone.SW, h = Phone.SH;
        g.gradient(new java.awt.geom.Rectangle2D.Double(-3, -3, w + 6, HORIZON + 8), 0, 0, 0, HORIZON, 0x3A2A78, 0xA2508F, 0xFF9A76, FOG);
        double sx = w * 0.66 - camX * 10;
        g.glow(sx, HORIZON - 62, 170, 0xFFE2A0, 0.8);
        g.circle(sx, HORIZON - 62, 35, 0xFFF3CF);
        for (int i = 0; i < 6; i++) {
            double cx = Math.floorMod((long) (i * 97 + clock * 3), 520L) - 90 - camX * 6, cy = 66 + i * 41 % 120;
            for (int k = 0; k < 3; k++) g.oval(cx + k * 13 - 10, cy + k * 5, 52 - k * 11, 6, Gfx.alpha(0xFFD9C9, 0.20));
        }
        for (int layer = 0; layer < 3; layer++) {
            int c = Gfx.mix(0x54306E, FOG, 0.72 - layer * 0.24);
            double bw = 22 + layer * 7;
            for (int i = 0; i < 26; i++) {
                int seed = Math.floorMod(i * 53 + layer * 31, 97);
                double bh = 26 + seed % 62 - layer * 5, bx = i * bw - 70 - camX * (6 + layer * 8), by = HORIZON - bh + layer * 5;
                if (bx > w + 5 || bx + bw < -5) continue;
                g.vgrad(bx, by, bw - 2, bh + 8, 1, c, Gfx.mix(c, FOG, 0.6));
                if (seed % 4 == 0) g.rect(bx + bw / 2 - 1, by - 9, 1.4, 9, c);
                if (layer > 0) for (int k = 0; k < 6; k++) if ((seed + k * 7) % 3 == 0) g.rect(bx + 4 + k % 2 * 8, by + 6 + k / 2 * 9, 3, 4, Gfx.alpha(0xFFE9A8, 0.65));
            }
        }
        g.vgrad(-3, HORIZON, w + 6, h - HORIZON + 3, 0, FOG, 0x8A7A6D);
        ground(g);
        objs.sort(Comparator.comparingDouble((Obj o) -> -o.z));
        // Trains stretch past the player, who is always on top of or in front of them; small things already passed are nearer.
        for (Obj o : objs) if (o.kind == Kind.TRAIN || o.z >= -0.3) object(g, o);
        player(g);
        for (Obj o : objs) if (o.kind != Kind.TRAIN && o.z < -0.3) object(g, o);
        hud(g);
    }

    private void ground(Gfx g) {
        // Grass and gravel scroll in bands; far ones fade into the haze.
        double seg = 5, off = dist % (seg * 2);
        for (int i = 11; i >= -1; i--) {
            double z0 = Math.max(NEAR, i * seg * 2 - off), z1 = Math.max(NEAR, (i + 1) * seg * 2 - off), m = Math.max(NEAR, i * seg * 2 + seg - off);
            if (z1 <= z0) continue;
            for (int s = -1; s <= 1; s += 2) {
                quad(g, fog(0x74AE57, z0), s * 1.7, 0, z0, s * 14, 0, z0, s * 14, 0, m, s * 1.7, 0, m);
                quad(g, fog(0x68A04C, z0), s * 1.7, 0, m, s * 14, 0, m, s * 14, 0, z1, s * 1.7, 0, z1);
                // Pavement edge between the gravel and the grass.
                quad(g, fog(0xC9BBAA, z0), s * 1.62, 0, z0, s * 1.86, 0, z0, s * 1.86, 0, z1, s * 1.62, 0, z1);
                quad(g, fog(0x8E8071, z0), s * 1.60, 0, z0, s * 1.64, 0, z0, s * 1.64, 0, z1, s * 1.60, 0, z1);
            }
            quad(g, fog(0x85766A, z0), -1.61, 0, z0, 1.61, 0, z0, 1.61, 0, z1, -1.61, 0, z1);
        }
        // Loose stones, in fixed spots so they stream past properly.
        double cell = 0.75, so = dist % cell;
        long row0 = (long) (dist / cell);
        for (int i = 24; i >= -4; i--) {
            double z = i * cell - so;
            if (z < NEAR) continue;
            for (int k = 0; k < 7; k++) {
                long seed = Math.floorMod((row0 + i) * 7919 + k * 104729, 9973L);
                double wx = -1.55 + seed % 311 / 100.0, wz = z + seed % 7 * 0.1, r = (0.012 + seed % 5 * 0.005) * scale(wz);
                g.oval(px(wx, wz), py(0, wz), r * 1.5, r, fog(seed % 2 == 0 ? 0xA79A8C : 0x6A5C51, wz));
            }
            long seed = Math.floorMod((row0 + i) * 6151, 997L);
            double gx = (seed % 2 == 0 ? 1 : -1) * (1.95 + seed % 11 * 0.09), gr = 0.09 * scale(z);
            g.poly(fog(0x4F8A39, z), px(gx, z) - gr, py(0, z), px(gx, z) - gr * 0.6, py(0, z) - gr * 1.6, px(gx, z), py(0, z) - gr * 0.5, px(gx, z) + gr * 0.7,
                py(0, z) - gr * 1.8, px(gx, z) + gr, py(0, z));
        }
        double tie = 1.05, to = dist % tie;
        for (int i = 38; i >= -3; i--) {
            double z = i * tie - to;
            if (z < NEAR) continue;
            for (int l = -1; l <= 1; l++) {
                if (z < 14) quad(g, 0x30201008, l - 0.43, 0, z - 0.07, l + 0.45, 0, z - 0.07, l + 0.45, 0, z, l - 0.43, 0, z);
                quad(g, fog(0x6B4B36, z), l - 0.42, 0.02, z, l + 0.42, 0.02, z, l + 0.42, 0.02, z + 0.34, l - 0.42, 0.02, z + 0.34);
                if (z < 20) quad(g, fog(0x8C6849, z), l - 0.42, 0.02, z + 0.25, l + 0.42, 0.02, z + 0.25, l + 0.42, 0.02, z + 0.34, l - 0.42, 0.02, z + 0.34);
            }
        }
        for (int l = -1; l <= 1; l++) for (int s = -1; s <= 1; s += 2) {
            double rx = l + s * 0.28;
            quad(g, 0x4A4E57, rx - 0.045, 0.02, NEAR, rx + 0.045, 0.02, NEAR, rx + 0.045, 0.02, 60, rx - 0.045, 0.02, 60);
            quad(g, 0xB9BFCB, rx - 0.028, 0.07, NEAR, rx + 0.028, 0.07, NEAR, rx + 0.028, 0.07, 60, rx - 0.028, 0.07, 60);
            quad(g, 0xF4F7FB, rx - 0.010, 0.07, NEAR, rx + 0.008, 0.07, NEAR, rx + 0.008, 0.07, 60, rx - 0.010, 0.07, 60);
        }
        double bl = 12, bo = dist % bl;
        int first = (int) (dist / bl);
        for (int i = 8; i >= -1; i--) {
            double z = i * bl - bo;
            for (int s = -1; s <= 1; s += 2) {
                building(g, s, z, bl * 0.8, Math.floorMod((first + i) * 31 + s * 17, 97));
                tree(g, s * 2.55, z + bl * 0.9);
            }
        }
    }

    private void building(Gfx g, int s, double z, double len, int seed) {
        int c = new int[]{0xD0714B, 0x8F74BC, 0x4E94AE, 0xE0AE4C, 0x8795A5}[seed % 5];
        double hgt = 3.6 + seed % 5 * 0.9, in = 3.1, out = 6.5, x0 = s < 0 ? -out : in, x1 = s < 0 ? -in : out, wx = s * in, end = z + len;
        if (end < NEAR) return;
        box(g, x0, x1, 0, hgt, z, end, c);
        double a = Math.max(NEAR, z);
        // Roof edge, darker ground floor and window rows.
        quad(g, fog(Gfx.mix(c, 0xFFFFFF, 0.45), a), wx, hgt - 0.16, a, wx, hgt, a, wx, hgt, end, wx, hgt - 0.16, end);
        quad(g, fog(Gfx.mix(c, 0, 0.62), a), wx, 0, a, wx, 0.75, a, wx, 0.75, end, wx, 0, end);
        int rows = (int) ((hgt - 1.1) / 0.95);
        for (int r = 0; r < rows; r++) for (int k = 0; k < 5; k++) {
            double w0 = z + 0.6 + k * 1.8, w1 = w0 + 1.05, wy = 1.1 + r * 0.95;
            if (w0 < NEAR || w0 > 62) continue;
            boolean lit = (seed + r * 5 + k * 3) % 3 != 0;
            if (w0 < 40) quad(g, fog(Gfx.mix(c, 0, 0.55), w0), wx, wy - 0.06, w0 - 0.08, wx, wy + 0.62, w0 - 0.08, wx, wy + 0.62, w1 + 0.08, wx, wy - 0.06, w1 + 0.08);
            fade(g, 0, py(wy + 0.56, w0), 0, py(wy, w0), fog(lit ? 0xFFF3C4 : 0x6D86A8, w0), fog(lit ? 0xFFC45E : 0x2F4563, w0),
                wx, wy, w0, wx, wy + 0.56, w0, wx, wy + 0.56, w1, wx, wy, w1);
            if (w0 < 16) quad(g, fog(Gfx.mix(c, 0, 0.55), w0), wx, wy, w0 + 0.49, wx, wy + 0.56, w0 + 0.49, wx, wy + 0.56, w0 + 0.56, wx, wy, w0 + 0.56);
        }
        // Striped shop awning.
        if (seed % 2 == 0) for (int k = 0; k < 6; k++) {
            double w0 = z + 1 + k * 0.7, ox = s * (in - 0.45);
            if (w0 >= NEAR) quad(g, fog(k % 2 == 0 ? 0xF7F3EC : 0xD9443F, w0), wx, 1.0, w0, ox, 0.72, w0, ox, 0.72, w0 + 0.7, wx, 1.0, w0 + 0.7);
        }
    }

    private void tree(Gfx g, double wx, double z) {
        if (z < -1.5 || z > 80) return;
        double k = scale(z), cx = px(wx, z), cy = py(0, z);
        g.oval(cx, cy, 0.42 * k, 0.12 * k, Gfx.alpha(0x000000, 0.22 * Math.max(0, 1 - z / 80)));
        g.poly(fog(0x6A4527, z), cx - 0.06 * k, cy, cx + 0.06 * k, cy, cx + 0.05 * k, cy - 0.8 * k, cx - 0.05 * k, cy - 0.8 * k);
        g.ball(cx - 0.2 * k, cy - 0.95 * k, 0.32 * k, fog(0x3C8A45, z));
        g.ball(cx + 0.2 * k, cy - 1.0 * k, 0.32 * k, fog(0x47984E, z));
        g.ball(cx, cy - 1.3 * k, 0.38 * k, fog(0x5AAE57, z));
    }

    private void object(Gfx g, Obj o) {
        double z = o.z;
        if (z > VIEW || z + o.len < NEAR) return;
        switch (o.kind) {
            case TRAIN -> train(g, o);
            case LOW -> {
                if (z < NEAR + 0.3) return;
                contact(g, o.lane - 0.5, o.lane + 0.5, z - 0.15, z + 0.4);
                box(g, o.lane - 0.4, o.lane - 0.32, 0, 0.8, z, z + 0.12, 0x8D99A6);
                box(g, o.lane + 0.32, o.lane + 0.4, 0, 0.8, z, z + 0.12, 0x8D99A6);
                stripes(g, o.lane, 0.38, 0.85, z);
            }
            case HIGH -> {
                if (z < NEAR + 0.3) return;
                contact(g, o.lane - 0.5, o.lane + 0.5, z - 0.15, z + 0.4);
                box(g, o.lane - 0.44, o.lane - 0.36, 0, 2.2, z, z + 0.12, 0x8D99A6);
                box(g, o.lane + 0.36, o.lane + 0.44, 0, 2.2, z, z + 0.12, 0x8D99A6);
                stripes(g, o.lane, 1.0, 2.0, z);
            }
            case COIN -> {
                if (z < -1) return;
                double s = scale(z), r = 0.36 * s, spin = Math.abs(Math.cos(clock * 5 + o.lane));
                double cx = px(o.lane, z), cy = py(o.y, z);
                double wide = 0.22 + 0.78 * spin;
                if (z < 25) g.oval(cx, py(o.y > 2 ? ROOF : 0, z), r * wide, r * 0.22, 0x38000000);
                g.oval(cx + r * 0.10, cy, r * wide, r, fog(0x9A5F00, z));
                g.oval(cx, cy, r * wide, r, fog(0xF2A60D, z));
                g.oval(cx, cy, r * 0.76 * wide, r * 0.76, fog(0xFFD84A, z));
                if (z < 30) {
                    g.oval(cx, cy, r * 0.30 * wide, r * 0.42, fog(0xF2A60D, z));
                    g.oval(cx - r * 0.36 * wide, cy - r * 0.42, r * 0.17 * wide, r * 0.17, 0xFFFBE0);
                }
            }
            default -> {
                if (z < -1) return;
                double s = scale(z), r = 0.6 * s, cx = px(o.lane, z), cy = py(o.y + Math.sin(clock * 4) * 0.1, z);
                powerIcon(g, o.kind, cx, cy, r);
            }
        }
    }

    private void powerIcon(Gfx g, Kind k, double cx, double cy, double r) {
        int c = k == Kind.MAGNET ? Theme.RED : k == Kind.DOUBLE ? Theme.PURPLE : Theme.TEAL;
        if (r > 14) g.glow(cx, cy, r * 1.9, c, 0.6);
        g.circle(cx, cy, r, 0xFFFFFF);
        g.ball(cx, cy, r * 0.86, c);
        if (k == Kind.DOUBLE) g.center("2x", cx, cy, Math.max(1, r), Gfx.BOLD, 0xFFFFFF);
        else if (k == Kind.MAGNET) {
            double t = r * 0.24, a = r * 0.36;
            g.stroke(t, 0xFFFFFF, cx - a, cy + a, cx - a, cy - a * 0.3, cx, cy - a, cx + a, cy - a * 0.3, cx + a, cy + a);
        } else g.poly(0xFFFFFF, cx, cy - r * 0.55, cx + r * 0.48, cy - r * 0.32, cx + r * 0.38, cy + r * 0.25, cx, cy + r * 0.58,
            cx - r * 0.38, cy + r * 0.25, cx - r * 0.48, cy - r * 0.32);
    }

    private void stripes(Gfx g, int lane, double y0, double y1, double z) {
        double x0 = lane - 0.46, x1 = lane + 0.46;
        box(g, x0, x1, y0, y1, z, z + 0.12, 0xF1F3F6);
        // Slanted hazard stripes.
        double hgt = y1 - y0, lean = 0.12, step = 0.92 / 4;
        for (int i = 0; i < 4; i++) {
            double a = x0 + i * step, b = a + step * 0.5;
            fade(g, 0, py(y1, z), 0, py(y0, z), fog(0xFF5A4F, z), fog(0xC92A2A, z), a, y0, z, b, y0, z, Math.min(x1, b + lean), y1, z, a + lean, y1, z);
        }
        double r = 0.07 * scale(z);
        for (int s = -1; s <= 1; s += 2) {
            double lx = px(lane + s * 0.38, z), ly = py(y1 + 0.08, z);
            if ((int) (clock * 3) % 2 == (s > 0 ? 1 : 0)) g.glow(lx, ly, r * 4, 0xFFB020, 0.7);
            g.ball(lx, ly, r, fog(0xFFB020, z));
        }
    }

    private void train(Gfx g, Obj o) {
        double x0 = o.lane - 0.45, x1 = o.lane + 0.45, z = o.z, end = o.z + o.len;
        contact(g, x0 - 0.12, x1 + 0.12, z - 0.25, end);
        if (o.ramp) {
            double top = z + RAMP;
            box(g, x0, x1, 0, ROOF, top, end, o.color);
            carriage(g, o, x0, x1, top, end);
            double a = Math.max(NEAR, z);
            if (top > a) {
                double ha = ROOF * (a - z) / RAMP;
                int side = fog(0x7A5230, a);
                if (camX < x0) quad(g, side, x0, 0, a, x0, ha, a, x0, ROOF, top, x0, 0, top);
                if (camX > x1) quad(g, side, x1, 0, a, x1, ha, a, x1, ROOF, top, x1, 0, top);
                quad(g, fog(0xB98249, a), x0, ha, a, x1, ha, a, x1, ROOF, top, x0, ROOF, top);
                for (int i = 1; i < 6; i++) {
                    double f = i / 6.0, sz = z + RAMP * f;
                    if (sz > a) quad(g, fog(0x9A6936, sz), x0, ROOF * f, sz, x1, ROOF * f, sz, x1, ROOF * f + 0.09, sz + 0.2, x0, ROOF * f + 0.09, sz + 0.2);
                }
            }
            return;
        }
        box(g, x0, x1, 0, ROOF, z, end, o.color);
        carriage(g, o, x0, x1, z, end);
        if (z <= NEAR) return;
        // Cab front: windscreen, stripe and lamps. Oncoming trains have their lamps lit.
        double f = z - 0.01;
        quad(g, fog(0x2B2F36, z), x0, 0, f, x1, 0, f, x1, 0.2, f, x0, 0.2, f);
        quad(g, fog(Gfx.mix(o.color, 0, 0.45), z), x0 + 0.06, 1.1, f, x1 - 0.06, 1.1, f, x1 - 0.06, 1.9, f, x0 + 0.06, 1.9, f);
        fade(g, 0, py(1.85, z), 0, py(1.15, z), fog(0x3D5670, z), fog(0x0D141C, z), x0 + 0.1, 1.15, f, x1 - 0.1, 1.15, f, x1 - 0.1, 1.85, f, x0 + 0.1, 1.85, f);
        quad(g, fog(0x2B2F36, z), o.lane - 0.02, 1.15, f, o.lane + 0.02, 1.15, f, o.lane + 0.02, 1.85, f, o.lane - 0.02, 1.85, f);
        quad(g, fog(0xFFC94D, z), o.lane - 0.2, 1.93, f, o.lane + 0.2, 1.93, f, o.lane + 0.2, 2.04, f, o.lane - 0.2, 2.04, f);
        quad(g, fog(0x9CC7E8, z), x0 + 0.16, 1.5, f, x0 + 0.4, 1.5, f, x0 + 0.52, 1.78, f, x0 + 0.16, 1.78, f);
        quad(g, fog(0xF4F6F8, z), x0, 0.72, f, x1, 0.72, f, x1, 0.84, f, x0, 0.84, f);
        double r = 0.1 * scale(z);
        for (int s = -1; s <= 1; s += 2) {
            double lx = px(o.lane + s * 0.27, z), ly = py(0.45, z);
            if (o.moving) g.glow(lx, ly, r * 6, 0xFFF3B0, 0.85);
            g.circle(lx, ly, r * 1.3, fog(0x2B2F36, z));
            g.circle(lx, ly, r, o.moving ? 0xFFF7D1 : fog(0x59636E, z));
        }
    }

    /** Windows, doors, stripe and roof vents along a train. */
    private void carriage(Gfx g, Obj o, double x0, double x1, double z, double end) {
        double a = Math.max(NEAR, z);
        if (end <= a || a > 60) return;
        for (int s = 0; s < 2; s++) {
            double wx = s == 0 ? x0 : x1;
            if (s == 0 ? camX >= x0 : camX <= x1) continue;
            quad(g, fog(0x23262C, a), wx, 0, a, wx, 0.2, a, wx, 0.2, end, wx, 0, end);
            quad(g, fog(0xF0F2F5, a), wx, 0.72, a, wx, 0.84, a, wx, 0.84, end, wx, 0.72, end);
            for (double w = z + 0.7; w + 1.3 < end; w += 1.75) {
                // Cut off whatever is already behind the camera instead of dropping the whole window.
                double w0 = Math.max(NEAR, w), w1 = w + 1.2, g0 = Math.max(NEAR, w + 0.1), g1 = w + 1.1;
                if (g1 <= NEAR + 0.05) continue;
                boolean door = Math.round((w - z - 0.7) / 1.75) % 3 == 1;
                double lo = door ? 0.25 : 1.1, mid = w + 0.57;
                if (door) quad(g, fog(Gfx.mix(o.color, 0xFFFFFF, 0.2), w0), wx, lo, w0, wx, 1.9, w0, wx, 1.9, w1, wx, lo, w1);
                fade(g, 0, py(1.75, g0), 0, py(1.1, g0), fog(0xFFF0BE, g0), fog(0xE8A24A, g0), wx, 1.1, g0, wx, 1.75, g0, wx, 1.75, g1, wx, 1.1, g1);
                if (door && mid > NEAR) quad(g, fog(0x23262C, w0), wx, lo, mid, wx, 1.9, mid, wx, 1.9, mid + 0.06, wx, lo, mid + 0.06);
            }
        }
        if (CAM_H + camY <= ROOF) return;
        for (double v = z + 1.6; v + 1 < end; v += 3.4) {
            if (v < NEAR) continue;
            double m = o.lane;
            quad(g, fog(Gfx.mix(o.color, 0, 0.35), v), m - 0.22, ROOF, v, m + 0.22, ROOF, v, m + 0.22, ROOF, v + 1, m - 0.22, ROOF, v + 1);
            if (v < 25) for (int k = 0; k < 3; k++) quad(g, fog(Gfx.mix(o.color, 0xFFFFFF, 0.3), v), m - 0.17, ROOF, v + 0.15 + k * 0.28, m + 0.17, ROOF, v + 0.15 + k * 0.28,
                m + 0.17, ROOF, v + 0.27 + k * 0.28, m - 0.17, ROOF, v + 0.27 + k * 0.28);
        }
    }

    private void player(Gfx g) {
        double s = scale(0), cx = px(x, 0), foot = py(y, 0), shadow = py(ground(), 0);
        g.oval(cx, shadow, 0.42 * s, 0.13 * s, 0x50000000);
        if (stumble > 2.2 && (int) (clock * 14) % 2 == 0) return;
        double u = s / 16;
        boolean air = y > ground() + 0.05;
        double lean = Math.max(-1, Math.min(1, (lane - x) * 1.5));
        var old = g.g.getTransform();
        g.g.translate(cx, foot);
        if (roll > 0) {
            g.g.translate(0, -5 * u);
            g.g.rotate(-(0.62 - roll) / 0.62 * Math.PI * 2);
            g.vgrad(-6.2 * u, -6.2 * u, 12.4 * u, 12.4 * u, 4.5 * u, 0x25C4BF, 0x0D7472);
            g.vgrad(-5.4 * u, -5.6 * u, 10.8 * u, 4.2 * u, 2 * u, 0x7A5233, 0x4A2E1B);
            g.vgrad(-5.2 * u, 1.8 * u, 10.4 * u, 3.4 * u, 1.6 * u, 0x4C51C4, 0x2C2F7E);
            g.rrect(-3 * u, -1.6 * u, 6 * u, 3 * u, u, 0xFF8A2B);
        } else {
            g.g.rotate(lean * 0.16);
            double t = clock * (9 + speed * 0.35), a = air ? 0.7 : Math.sin(t);
            double bob = air ? 0 : Math.abs(Math.cos(t)) * u;
            // Blocky runner seen from behind: legs, arms, body with backpack, head.
            limb(g, -2.1 * u, -10 * u - bob, 3.8 * u, 10 * u, a, 0x3B3F9E, 0xE9ECF1);
            limb(g, 2.1 * u, -10 * u - bob, 3.8 * u, 10 * u, -a, 0x3B3F9E, 0xE9ECF1);
            limb(g, -6 * u, -20 * u - bob, 3.4 * u, 9.5 * u, -a, 0x128583, 0xC68E6F);
            limb(g, 6 * u, -20 * u - bob, 3.4 * u, 9.5 * u, a, 0x128583, 0xC68E6F);
            double b = -bob;
            g.rrect(-1.6 * u, -21.6 * u + b, 3.2 * u, 2.4 * u, 0.6 * u, 0xA9714F);
            g.vgrad(-4.6 * u, -20.6 * u + b, 9.2 * u, 11.4 * u, 1.5 * u, 0x2AC9C4, 0x0E7E7B);
            g.rect(-4.4 * u, -10.6 * u + b, 8.8 * u, 1.3 * u, 0x0A5A58);
            // Backpack with straps, pocket and a shine.
            g.vgrad(-3.7 * u, -19.8 * u + b, 7.4 * u, 8.8 * u, 1.8 * u, 0xFF8B32, 0xC4460A);
            g.vgrad(-2.6 * u, -15.4 * u + b, 5.2 * u, 3.5 * u, u, 0xFFB169, 0xF27A21);
            g.line(-2 * u, -14.2 * u + b, 2 * u, -14.2 * u + b, 0.35 * u, 0x9A3807);
            g.rrect(-0.9 * u, -20.6 * u + b, 1.8 * u, 1.2 * u, 0.5 * u, 0x8A3206);
            g.rrect(-3 * u, -19.2 * u + b, 1.1 * u, 5 * u, 0.5 * u, Gfx.alpha(0xFFFFFF, 0.28));
            // Head: skin, hair and a cap worn backwards.
            g.vgrad(-4.1 * u, -28.8 * u + b, 8.2 * u, 8 * u, 1.3 * u, 0xDCA684, 0xB67C5A);
            g.vgrad(-4.4 * u, -26.6 * u + b, 8.8 * u, 4 * u, 1.1 * u, 0x7A5233, 0x4A2E1B);
            g.vgrad(-4.6 * u, -30 * u + b, 9.2 * u, 5 * u, 2 * u, 0xFF6B5E, 0xC62828);
            g.rrect(-3.4 * u, -25.8 * u + b, 6.8 * u, 1.5 * u, 0.7 * u, 0x961B1B);
            g.rrect(-3.2 * u, -29.4 * u + b, 3 * u, 1.1 * u, 0.5 * u, Gfx.alpha(0xFFFFFF, 0.35));
        }
        g.g.setTransform(old);
        if (shield > 0) g.ring(cx, foot - 0.85 * s, 1.05 * s, 3, Gfx.alpha(Theme.TEAL, 0.65 + 0.25 * Math.sin(clock * 6)));
        if (magnet > 0) g.ring(cx, foot - 0.85 * s, (0.6 + clock * 1.3 % 0.6) * s, 2, Gfx.alpha(Theme.RED, 0.45));
    }

    private static void limb(Gfx g, double x, double y, double w, double h, double swing, int c, int end) {
        // Seen from behind, a swinging limb mostly looks shorter or longer.
        double len = h * (0.82 + 0.18 * swing);
        g.vgrad(x - w / 2, y, w, len, w * 0.28, Gfx.mix(c, 0xFFFFFF, 0.12), Gfx.mix(c, 0, 0.22));
        g.vgrad(x - w * 0.54, y + len - h * 0.25, w * 1.08, h * 0.25, w * 0.25, Gfx.mix(end, 0xFFFFFF, 0.18), Gfx.mix(end, 0, 0.25));
    }

    private void hud(Gfx g) {
        double w = Phone.SW;
        if (flash > 0) g.rect(-3, -3, w + 6, Phone.SH + 6, Gfx.alpha(0xFFFFFF, flash));
        if (state == State.READY) return;
        g.rrect(w - 124, 48, 110, 56, 16, 0x70000000);
        g.right(String.valueOf(score), w - 26, 68, 22, Gfx.BOLD, dbl > 0 ? 0xE2B5FF : Theme.TEXT);
        g.ball(w - 32, 90, 6.5, 0xFFC928);
        g.right(String.valueOf(coins), w - 44, 90, 13, Gfx.SEMI, 0xFFE58A);
        double ty = 62;
        if (magnet > 0) ty = timer(g, Kind.MAGNET, magnet / 9, ty);
        if (dbl > 0) ty = timer(g, Kind.DOUBLE, dbl / 10, ty);
        if (shield > 0) timer(g, Kind.SHIELD, 1, ty);
    }

    private double timer(Gfx g, Kind k, double left, double y) {
        powerIcon(g, k, 28, y, 12);
        g.rrect(46, y - 3, 60, 6, 3, 0x70000000);
        g.rrect(46, y - 3, Math.max(6, 60 * left), 6, 3, 0xFFFFFF);
        return y + 30;
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.vgrad(x, y, s, s, 0, 0x5B3F8C, 0xF7B68A);
        double cx = x + s / 2;
        g.poly(0x8A7A6D, x, y + s, x + s, y + s, cx + s * .1, y + s * .42, cx - s * .1, y + s * .42);
        g.line(x + s * .2, y + s, cx - s * .04, y + s * .42, s * .035, 0xE3E6EC);
        g.line(x + s * .8, y + s, cx + s * .04, y + s * .42, s * .035, 0xE3E6EC);
        g.rrect(cx - s * .23, y + s * .2, s * .46, s * .52, s * .07, 0xE74C3C);
        g.rrect(cx - s * .17, y + s * .27, s * .34, s * .17, s * .03, 0x16202B);
        g.rect(cx - s * .23, y + s * .5, s * .46, s * .05, 0xFFFFFF);
        g.circle(cx - s * .13, y + s * .62, s * .04, 0xFFF3B0);
        g.circle(cx + s * .13, y + s * .62, s * .04, 0xFFF3B0);
    }
}
