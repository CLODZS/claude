package com.clodzs.phone.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Everything the phone remembers, kept in one JSON file. */
public final class Store {
    public static final class Note {
        public String text = "";
        public long edited;
    }

    public static final class Data {
        public List<Note> notes = new ArrayList<>();
        public Map<String, Integer> best = new TreeMap<>();
        public int wallpaper = 0;
        /** File name of a photo used as wallpaper, or empty for a built-in one. */
        public String photoWallpaper = "";
        public int size = 1;
        public boolean leftSide = false;
        /** Set once the phone has been dragged somewhere; its centre as a fraction of the window. */
        public volatile boolean moved = false;
        public volatile double posX = 0.5, posY = 0.5;
        public boolean sounds = true;
        public int coins = 0;
        public int volume = 60;
        public String browserPath = "";
        /** The phone's keys as the clash check last left them, so a key the player changes afterwards is recognised. */
        public volatile Map<String, String> keys = new TreeMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public final Path dir;
    private final Path file;
    public Data data = new Data();
    private boolean dirty;

    public Store(Path dir) {
        this.dir = dir;
        file = dir.resolve("phone.json");
        if (!Files.exists(file)) return;
        try {
            Data d = GSON.fromJson(Files.readString(file), Data.class);
            if (d != null) data = d;
        } catch (Exception e) {
            // Never overwrite notes we failed to read: put the damaged file aside first.
            try {
                Files.move(file, dir.resolve("phone-damaged-" + System.currentTimeMillis() + ".json"));
            } catch (Exception ignored) {
            }
        }
        if (data.notes == null) data.notes = new ArrayList<>();
        data.notes.removeIf(n -> n == null || n.text == null);
        if (data.best == null) data.best = new TreeMap<>();
        if (data.photoWallpaper == null) data.photoWallpaper = "";
        if (data.browserPath == null) data.browserPath = "";
        if (data.keys == null) data.keys = new TreeMap<>();
    }

    public void touch() {
        dirty = true;
    }

    public void save() {
        if (!dirty) return;
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve("phone.json.tmp");
            Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } catch (Exception e) {
            System.err.println("[PocketPhone] Could not save phone data: " + e);
        }
    }

    public int best(String game) {
        return data.best.getOrDefault(game, 0);
    }

    /** Returns true when this is a new record. */
    public boolean score(String game, int score) {
        if (score <= best(game)) return false;
        data.best.put(game, score);
        touch();
        return true;
    }
}
