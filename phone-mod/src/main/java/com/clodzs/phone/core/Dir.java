package com.clodzs.phone.core;

public enum Dir {
    UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);

    public final int dx, dy;

    Dir(int dx, int dy) {
        this.dx = dx;
        this.dy = dy;
    }

    public boolean opposite(Dir other) {
        return dx == -other.dx && dy == -other.dy;
    }
}
