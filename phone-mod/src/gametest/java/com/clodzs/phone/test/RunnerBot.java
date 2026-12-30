package com.clodzs.phone.test;

import com.clodzs.phone.apps.RailRush;
import com.clodzs.phone.core.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Plays Rail Rush with plain look-ahead rules. If this bot gets far, the generated track is fair. */
public final class RunnerBot {
    static Object get(Object o, String f) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field x = c.getDeclaredField(f);
                x.setAccessible(true);
                return x.get(o);
            } catch (NoSuchFieldException e) {
                // look in the parent
            }
        }
        throw new NoSuchFieldException(f);
    }

    static double num(Object o, String f) throws Exception {
        return ((Number) get(o, f)).doubleValue();
    }

    /** Distance to the next thing in this lane we could not jump or roll past. */
    static double wall(List<?> objs, int lane, double speed) throws Exception {
        double best = 200;
        for (Object o : objs) {
            if (((Number) get(o, "lane")).intValue() != lane || !get(o, "kind").toString().equals("TRAIN") || (boolean) get(o, "ramp")) continue;
            double z = num(o, "z"), end = z + num(o, "len");
            if (end < -0.5) continue;
            if ((boolean) get(o, "moving")) z -= z * 6 / (speed + 6);
            best = Math.min(best, Math.max(0, z));
        }
        return best;
    }

    public static void main(String[] a) throws Exception {
        Path out = Path.of(a[0]);
        Files.createDirectories(out);
        Phone phone = new Phone(new Snapshots.FakeHost(), Files.createTempDirectory("bot"));
        phone.setMode(Phone.Mode.OPEN);
        phone.launch("railrush");
        phone.step(0.3);
        RailRush game = (RailRush) phone.app("railrush");
        int shots = 0, n = 25;
        double[] dists = new double[n];
        for (int run = 0; run < n; run++) {
            for (int i = 0; i < 60; i++) phone.step(1 / 60.0);
            phone.key(Keys.SPACE, false);
            phone.step(1 / 60.0);
            for (int f = 0; f < 60 * 240 && get(game, "state").toString().equals("PLAYING"); f++) {
                List<?> objs = (List<?>) get(game, "objs");
                int lane = (int) num(game, "lane");
                double speed = num(game, "speed"), x = num(game, "x"), y = num(game, "y");
                if (Math.abs(x - lane) < 0.05) {
                    double here = wall(objs, lane, speed);
                    int go = 0;
                    double best = here;
                    for (int d = -1; d <= 1; d += 2) {
                        if (Math.abs(lane + d) > 1) continue;
                        double w = wall(objs, lane + d, speed);
                        // A lane two steps away counts through the one in between.
                        if (Math.abs(lane + 2 * d) <= 1 && w > speed * 0.45) w = Math.max(w, wall(objs, lane + 2 * d, speed) - 1);
                        if (wall(objs, lane + d, speed) > speed * 0.3 && w > best + 1) {
                            best = w;
                            go = d;
                        }
                    }
                    boolean busy = false;
                    for (Object o : objs) {
                        String k = get(o, "kind").toString();
                        double z = num(o, "z");
                        if (!k.equals("LOW") && !k.equals("HIGH") || z < -0.4) continue;
                        double l = num(o, "lane");
                        if (l == lane && z < speed * 0.22 && y < 1) {
                            phone.key(k.equals("LOW") ? Keys.UP : Keys.DOWN, false);
                            busy = true;
                            break;
                        }
                        if (go != 0 && l == lane + go && z < speed * 0.3) busy = true;
                    }
                    if (!busy && go != 0 && here < speed * 2.2) phone.key(go < 0 ? Keys.LEFT : Keys.RIGHT, false);
                }
                phone.step(1 / 60.0);
                if (f % 400 == 399 && shots < 10) ImageIO.write(phone.render(760), "png", out.resolve("run" + shots++ + ".png").toFile());
            }
            dists[run] = num(game, "dist");
            if (run < 3 && !get(game, "state").toString().equals("PLAYING")) ImageIO.write(phone.render(760), "png", out.resolve("death" + run + ".png").toFile());
            if (get(game, "state").toString().equals("PLAYING")) phone.home();
            phone.launch("railrush");
        }
        java.util.Arrays.sort(dists);
        System.out.println("bot distances: " + java.util.Arrays.stream(dists).mapToObj(d -> String.valueOf((int) d)).toList());
        System.exit(0);
    }
}
