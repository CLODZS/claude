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
    private static final double CAM_BACK = 4.6, FOCAL = 330, HORIZON = 265;
    private static final int[] TRAINS = {0x2E86DE, 0xE74C3C, 0x27AE60, 0x8E44AD, 0xF39C12};
    private static final int FOG = 0xF7B68A;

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
        return HORIZON + (3.5 + camY - wy) * scale(z);
    }

    private static int fog(int c, double z) {
        return Gfx.mix(c, FOG, Math.pow(Math.max(0, z) / VIEW, 1.5));
    }

    private void quad(Gfx g, int c, double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2,
                      double z2, double x3, double y3, double z3) {
        g.poly(c, px(x0, z0), py(y0, z0), px(x1, z1), py(y1, z1), px(x2, z2), py(y2, z2), px(x3, z3), py(y3, z3));
    }

    private static final double NEAR = -3.4;

    /** Box from z0 to z1. Only the faces the camera can see are drawn. */
    private void box(Gfx g, double x0, double x1, double y0, double y1, double z0, double z1, int c) {
        z0 = Math.max(NEAR, z0);
        if (z1 <= z0) return;
        int shade = fog(Gfx.mix(c, 0, 0.35), z0);
        double cam = camX;
        if (cam < x0) quad(g, shade, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
        if (cam > x1) quad(g, shade, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        if (3.5 + camY > y1) quad(g, fog(Gfx.mix(c, 0xFFFFFF, 0.22), z0), x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
        if (z0 > NEAR) quad(g, fog(c, z0), x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
    }

    @Override
    protected void scene(Gfx g) {
        double w = Phone.SW, h = Phone.SH;
        g.vgrad(-3, -3, w + 6, HORIZON + 20, 0, 0x5B3F8C, FOG);
        g.circle(w * 0.7 - camX * 12, HORIZON - 60, 34, 0xFFE3A3);
        for (int layer = 0; layer < 2; layer++) {
            int c = Gfx.mix(0x6A4A86, FOG, 0.55 - layer * 0.25);
            for (int i = 0; i < 14; i++) {
                double bw = 34, bh = 30 + (i * 37 + layer * 23) % 60;
                double bx = i * bw - 60 - camX * (10 + layer * 10);
                g.rect(bx, HORIZON - bh + layer * 14, bw - 3 * layer, bh + 10, c);
            }
        }
        g.rect(-3, HORIZON, w + 6, h - HORIZON + 3, FOG);
        ground(g);
        objs.sort(Comparator.comparingDouble((Obj o) -> -o.z));
        // Trains stretch past the player, who is always on top of or in front of them; small things already passed are nearer.
        for (Obj o : objs) if (o.kind == Kind.TRAIN || o.z >= -0.3) object(g, o);
        player(g);
        for (Obj o : objs) if (o.kind != Kind.TRAIN && o.z < -0.3) object(g, o);
        hud(g);
    }

    private void ground(Gfx g) {
        // Stripes scroll with distance; far ones fade out in the fog.
        double seg = 6, off = dist % (seg * 2);
        for (int i = 9; i >= -1; i--) {
            double z0 = Math.max(NEAR, i * seg * 2 - off), z1 = Math.max(NEAR, (i + 1) * seg * 2 - off);
            if (z1 <= z0) continue;
            double m = Math.max(NEAR, i * seg * 2 + seg - off);
            for (int s = -1; s <= 1; s += 2) {
                quad(g, fog(0x6FA35A, z0), s * 1.7, 0, z0, s * 14, 0, z0, s * 14, 0, m, s * 1.7, 0, m);
                quad(g, fog(0x659A50, z0), s * 1.7, 0, m, s * 14, 0, m, s * 14, 0, z1, s * 1.7, 0, z1);
            }
            quad(g, fog(0x8A7A6D, z0), -1.7, 0, z0, 1.7, 0, z0, 1.7, 0, z1, -1.7, 0, z1);
        }
        double tie = 1.8, to = dist % tie;
        for (int i = 26; i >= -2; i--) {
            double z = i * tie - to;
            if (z < NEAR) continue;
            for (int l = -1; l <= 1; l++) quad(g, fog(0x5B4334, z), l - 0.42, 0, z, l + 0.42, 0, z, l + 0.42, 0, z + 0.55, l - 0.42, 0, z + 0.55);
        }
        for (int l = -1; l <= 1; l++) {
            for (int s = -1; s <= 1; s += 2) {
                double rx = l + s * 0.28;
                quad(g, 0xC9CDD6, rx - 0.025, 0.03, NEAR, rx + 0.025, 0.03, NEAR, rx + 0.025, 0.03, 55, rx - 0.025, 0.03, 55);
            }
        }
        // Buildings and lamp posts rushing past give the sense of speed.
        double bl = 12, bo = dist % bl;
        int first = (int) (dist / bl);
        for (int i = 8; i >= -1; i--) {
            double z = i * bl - bo;
            for (int s = -1; s <= 1; s += 2) {
                int seed = Math.floorMod((first + i) * 31 + s * 17, 97);
                int c = new int[]{0xC96F4A, 0x8C6BB1, 0x4E8FA8, 0xD9A441, 0x7A8B99}[seed % 5];
                double hgt = 3 + seed % 5 * 0.9;
                double in = 3.1, out = 6;
                double x0 = s < 0 ? -out : in, x1 = s < 0 ? -in : out;
                box(g, x0, x1, 0, hgt, z, z + bl * 0.8, c);
                if (z > NEAR) {
                    double wx = s * in;
                    for (int r = 0; r < 2; r++) for (int k = 0; k < 3; k++) {
                        double wz = z + 1.4 + k * 2.8, wy = 1 + r * 1.3;
                        quad(g, fog(0xFFE9A8, wz), wx, wy, wz, wx, wy + 0.7, wz, wx, wy + 0.7, wz + 1.3, wx, wy, wz + 1.3);
                    }
                }
            }
        }
    }

    private void object(Gfx g, Obj o) {
        double z = o.z;
        if (z > VIEW || z + o.len < NEAR) return;
        switch (o.kind) {
            case TRAIN -> train(g, o);
            case LOW -> {
                if (z < NEAR + 0.3) return;
                box(g, o.lane - 0.4, o.lane - 0.32, 0, 0.8, z, z + 0.12, 0x8D99A6);
                box(g, o.lane + 0.32, o.lane + 0.4, 0, 0.8, z, z + 0.12, 0x8D99A6);
                stripes(g, o.lane, 0.38, 0.85, z);
            }
            case HIGH -> {
                if (z < NEAR + 0.3) return;
                box(g, o.lane - 0.44, o.lane - 0.36, 0, 2.2, z, z + 0.12, 0x8D99A6);
                box(g, o.lane + 0.36, o.lane + 0.44, 0, 2.2, z, z + 0.12, 0x8D99A6);
                stripes(g, o.lane, 1.0, 2.0, z);
            }
            case COIN -> {
                if (z < -1) return;
                double s = scale(z), r = 0.36 * s, spin = Math.abs(Math.cos(clock * 5 + o.lane));
                double cx = px(o.lane, z), cy = py(o.y, z);
                g.oval(cx, cy, r * (0.25 + 0.75 * spin), r, fog(0xD98E04, z));
                g.oval(cx, cy, r * 0.78 * (0.2 + 0.8 * spin), r * 0.78, fog(0xFFD43B, z));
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
        g.circle(cx, cy, r, 0xFFFFFF);
        g.circle(cx, cy, r * 0.86, c);
        if (k == Kind.DOUBLE) g.center("2x", cx, cy, Math.max(1, r), Gfx.BOLD, 0xFFFFFF);
        else if (k == Kind.MAGNET) {
            double t = r * 0.24, a = r * 0.36;
            g.stroke(t, 0xFFFFFF, cx - a, cy + a, cx - a, cy - a * 0.3, cx, cy - a, cx + a, cy - a * 0.3, cx + a, cy + a);
        } else g.poly(0xFFFFFF, cx, cy - r * 0.55, cx + r * 0.48, cy - r * 0.32, cx + r * 0.38, cy + r * 0.25, cx, cy + r * 0.58,
            cx - r * 0.38, cy + r * 0.25, cx - r * 0.48, cy - r * 0.32);
    }

    private void stripes(Gfx g, int lane, double y0, double y1, double z) {
        double x0 = lane - 0.46, step = 0.92 / 6;
        for (int i = 0; i < 6; i++) {
            quad(g, fog(i % 2 == 0 ? 0xF4F6F8 : 0xE5383B, z), x0 + i * step, y0, z, x0 + (i + 1) * step, y0, z,
                x0 + (i + 1) * step, y1, z, x0 + i * step, y1, z);
        }
    }

    private void train(Gfx g, Obj o) {
        double x0 = o.lane - 0.45, x1 = o.lane + 0.45, z = o.z, end = o.z + o.len;
        if (o.ramp) {
            double top = z + RAMP;
            box(g, x0, x1, 0, ROOF, top, end, o.color);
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
        if (z <= NEAR) return;
        // Cab front: windscreen, stripe and lamps. Oncoming trains have their lamps lit.
        double f = z - 0.01;
        quad(g, fog(0x16202B, z), x0 + 0.1, 1.15, f, x1 - 0.1, 1.15, f, x1 - 0.1, 1.85, f, x0 + 0.1, 1.85, f);
        quad(g, fog(0x9CC7E8, z), x0 + 0.16, 1.5, f, x0 + 0.4, 1.5, f, x0 + 0.52, 1.78, f, x0 + 0.16, 1.78, f);
        quad(g, fog(0xF4F6F8, z), x0, 0.72, f, x1, 0.72, f, x1, 0.84, f, x0, 0.84, f);
        double r = 0.1 * scale(z);
        for (int s = -1; s <= 1; s += 2) {
            double lx = px(o.lane + s * 0.27, z), ly = py(0.45, z);
            if (o.moving) g.circle(lx, ly, r * 2.4, Gfx.alpha(0xFFF3B0, 0.35));
            g.circle(lx, ly, r, o.moving ? 0xFFF7D1 : fog(0x59636E, z));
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
            g.rrect(-6 * u, -6 * u, 12 * u, 12 * u, 3 * u, 0x16A3A0);
            g.rect(-5 * u, -5 * u, 10 * u, 4 * u, 0x5A3A22);
            g.rect(-5 * u, 2 * u, 10 * u, 3 * u, 0x3B3F9E);
        } else {
            g.g.rotate(lean * 0.16);
            double t = clock * (9 + speed * 0.35), a = air ? 0.7 : Math.sin(t);
            double bob = air ? 0 : Math.abs(Math.cos(t)) * u;
            // Blocky runner seen from behind: legs, arms, body with backpack, head.
            limb(g, -2.1 * u, -10 * u - bob, 3.8 * u, 10 * u, a, 0x3B3F9E, 0x4A4A4A);
            limb(g, 2.1 * u, -10 * u - bob, 3.8 * u, 10 * u, -a, 0x3B3F9E, 0x4A4A4A);
            limb(g, -6 * u, -20 * u - bob, 3.4 * u, 9.5 * u, -a, 0x128583, 0xC68E6F);
            limb(g, 6 * u, -20 * u - bob, 3.4 * u, 9.5 * u, a, 0x128583, 0xC68E6F);
            g.rect(-4.4 * u, -20.5 * u - bob, 8.8 * u, 11 * u, 0x16A3A0);
            g.rrect(-3.4 * u, -19.5 * u - bob, 6.8 * u, 8 * u, 1.2 * u, 0xE8590C);
            g.rect(-2.4 * u, -15.5 * u - bob, 4.8 * u, 3 * u, 0xFF922B);
            g.rect(-4 * u, -28.5 * u - bob, 8 * u, 8 * u, 0xC68E6F);
            g.rect(-4.2 * u, -29 * u - bob, 8.4 * u, 6.4 * u, 0x5A3A22);
        }
        g.g.setTransform(old);
        if (shield > 0) g.ring(cx, foot - 0.85 * s, 1.05 * s, 3, Gfx.alpha(Theme.TEAL, 0.65 + 0.25 * Math.sin(clock * 6)));
        if (magnet > 0) g.ring(cx, foot - 0.85 * s, (0.6 + clock * 1.3 % 0.6) * s, 2, Gfx.alpha(Theme.RED, 0.45));
    }

    private static void limb(Gfx g, double x, double y, double w, double h, double swing, int c, int end) {
        // Seen from behind, a swinging limb mostly looks shorter or longer.
        double len = h * (0.82 + 0.18 * swing);
        g.rect(x - w / 2, y, w, len, c);
        g.rect(x - w / 2, y + len - h * 0.25, w, h * 0.25, end);
    }

    private void hud(Gfx g) {
        double w = Phone.SW;
        if (flash > 0) g.rect(-3, -3, w + 6, Phone.SH + 6, Gfx.alpha(0xFFFFFF, flash));
        if (state == State.READY) return;
        g.rrect(w - 124, 48, 110, 56, 16, 0x70000000);
        g.right(String.valueOf(score), w - 26, 68, 22, Gfx.BOLD, dbl > 0 ? 0xE2B5FF : Theme.TEXT);
        g.circle(w - 32, 90, 6, 0xFFD43B);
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
