package com.clodzs.phone.core;

/**
 * One app. Coordinates are screen units: x 0..Phone.SW, y 0..Phone.SH, with the status bar above Phone.TOP and the
 * home indicator below Phone.BOTTOM. All methods run on the phone thread.
 */
public abstract class App {
    public final String id, name;
    protected Phone phone;
    private double startX, startY;
    private boolean swiped;

    protected App(String id, String name) {
        this.id = id;
        this.name = name;
    }

    /** Draw the icon art into a square already clipped to rounded corners. */
    public abstract void icon(Gfx g, double x, double y, double s);

    public abstract void draw(Gfx g);

    public void onOpen() {}

    /** Left the app, or the phone was put away. Save and pause here. */
    public void onPause() {}

    /** The phone came back out with this app still open. */
    public void onResume() {}

    public void onShutdown() {}

    public void update(double dt) {}

    public void tap(double x, double y) {}

    public void press(double x, double y) {}

    public void drag(double x, double y) {}

    public void release(double x, double y) {}

    public void swipe(Dir dir) {}

    /** amount is positive when scrolling up. */
    public void scroll(double amount) {}

    public boolean key(int key, boolean ctrl) {
        return false;
    }

    public void type(String s) {}

    /** True while keystrokes are text, so letter keybinds must not close the phone. */
    public boolean typing() {
        return false;
    }

    /** Return true if the app handled it (e.g. went back one page). */
    public boolean back() {
        return false;
    }

    public int fps() {
        return 30;
    }

    public boolean dockable() {
        return false;
    }

    // Phone turns raw mouse input into taps and swipes here.
    final void rawPress(double x, double y) {
        startX = x;
        startY = y;
        swiped = false;
        press(x, y);
    }

    final void rawDrag(double x, double y) {
        double dx = x - startX, dy = y - startY;
        if (!swiped && Math.max(Math.abs(dx), Math.abs(dy)) > 26) {
            swiped = true;
            swipe(Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? Dir.RIGHT : Dir.LEFT) : (dy > 0 ? Dir.DOWN : Dir.UP));
        }
        drag(x, y);
    }

    final void rawRelease(double x, double y) {
        release(x, y);
        if (!swiped && Math.hypot(x - startX, y - startY) < 12) tap(x, y);
    }
}
