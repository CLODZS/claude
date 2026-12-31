package com.clodzs.phone.core;

import java.nio.file.Path;

/** Everything the phone needs from the game. Called from the phone thread, so implementations must hop threads themselves. */
public interface Host {
    record Info(boolean inWorld, int x, int y, int z, String dimension, long day, int minuteOfDay, int fps, int ping,
                String player, String place) {
        public static final Info NONE = new Info(false, 0, 0, 0, "", 0, 0, 0, 0, "", "");
    }

    enum Sound { TAP, COIN, JUMP, CRASH, WIN, SHUTTER, ALARM, POP, WHOOSH }

    Info info();

    void sound(Sound sound, float pitch);

    /** Shown in the game even while the phone is closed. */
    void notify(String title, String text);

    /** Saves the part of the game view that sits behind the phone's transparent viewfinder. */
    void takePhoto(Path file, Runnable done);

    /** Turn the player's head, so you can aim the camera by dragging on the viewfinder. */
    void look(double dx, double dy);

    void selfie(boolean on);

    /** The phone's main keys, for example "Z, J, U". */
    String keys();

    /** Moves phone keys that clash with other ones. */
    void fixKeys();

    void copy(String text);

    void paste(java.util.function.Consumer<String> result);
}
