package com.clodzs.phone.core;

/** GLFW key codes, which is what Minecraft hands us. */
public final class Keys {
    public static final int SPACE = 32, A = 65, C = 67, D = 68, R = 82, S = 83, V = 86, W = 87;
    public static final int ESCAPE = 256, ENTER = 257, BACKSPACE = 259, DELETE = 261;
    public static final int RIGHT = 262, LEFT = 263, DOWN = 264, UP = 265, HOME = 268, END = 269, NUM_ENTER = 335;

    private Keys() {}

    /** Arrow keys and WASD both work as directions; null when the key is neither. */
    public static Dir dir(int key) {
        return switch (key) {
            case LEFT, A -> Dir.LEFT;
            case RIGHT, D -> Dir.RIGHT;
            case UP, W -> Dir.UP;
            case DOWN, S -> Dir.DOWN;
            default -> null;
        };
    }

    public static boolean confirm(int key) {
        return key == SPACE || key == ENTER || key == NUM_ENTER;
    }
}
