package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;

/** Shared bits for the games: start and game over screens, score keeping, pausing. */
abstract class Game extends App {
    enum State { READY, PLAYING, PAUSED, OVER }

    protected State state = State.READY;
    protected int score;
    private boolean record;
    private double overTime;

    protected Game(String id, String name) {
        super(id, name);
    }

    protected abstract void reset();

    protected abstract void tick(double dt);

    protected abstract void scene(Gfx g);

    /** One-line instructions for the start screen. */
    protected abstract String help();

    /** A direction, from the arrow keys, WASD or a mouse swipe. */
    protected void move(Dir d) {}

    protected void action() {}

    protected final void over() {
        state = State.OVER;
        overTime = 0;
        record = phone.store.score(id, score);
        phone.sound(record && score > 0 ? Host.Sound.WIN : Host.Sound.CRASH, 1);
    }

    protected final void begin() {
        score = 0;
        reset();
        state = State.PLAYING;
    }

    @Override
    public void onPause() {
        if (state == State.PLAYING) state = State.PAUSED;
    }

    @Override
    public int fps() {
        return 60;
    }

    @Override
    public final void update(double dt) {
        overTime += dt;
        if (state == State.PLAYING) tick(dt);
    }

    /** Continue from any menu; false if a round is already running. */
    private boolean advance() {
        switch (state) {
            case READY -> begin();
            case PAUSED -> state = State.PLAYING;
            // Short delay so the key that got you killed does not also skip the score screen.
            case OVER -> {
                if (overTime > 0.5) begin();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        Dir d = Keys.dir(key);
        if (state != State.PLAYING) return Keys.confirm(key) && advance();
        if (d != null) move(d);
        else if (Keys.confirm(key)) action();
        return true;
    }

    @Override
    public void swipe(Dir d) {
        if (state == State.PLAYING) move(d);
    }

    @Override
    public void press(double x, double y) {
        // Tap games should react on the press, not on the release.
        if (state == State.PLAYING) action();
    }

    @Override
    public void tap(double x, double y) {
        if (state != State.PLAYING) advance();
    }

    @Override
    public final void draw(Gfx g) {
        scene(g);
        if (state == State.PLAYING) return;
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, 0x80000000);
        double cx = Phone.SW / 2.0;
        g.shadow(30, 216, Phone.SW - 60, 290, 28, 26, 0.5);
        g.vgrad(30, 210, Phone.SW - 60, 290, 28, 0xF52E2E33, 0xF518181B);
        g.outline(30.5, 210.5, Phone.SW - 61, 289, 27.5, 1, Gfx.alpha(0xFFFFFF, 0.14));
        if (state == State.OVER) {
            g.center(record && score > 0 ? "New best!" : "Game over", cx, 252, 24, Gfx.BOLD, record && score > 0 ? Theme.YELLOW : Theme.TEXT);
            g.center(String.valueOf(score), cx, 312, 52, Gfx.BOLD, Theme.TEXT);
            g.center("Best " + phone.store.best(id), cx, 360, 15, Gfx.SEMI, Theme.DIM);
        } else {
            Phone.drawIcon(g, this, cx - 32, 236, 64);
            g.center(state == State.PAUSED ? "Paused" : name, cx, 326, 24, Gfx.BOLD, Theme.TEXT);
            g.paragraph(help(), cx, 358, Phone.SW - 100, 13.5, Theme.DIM, true);
        }
        g.button(state == State.OVER ? "Play again" : state == State.PAUSED ? "Resume" : "Play", cx, 452, 180, 46, Theme.GREEN, 0x06210D);
        g.center("or press Space", cx, 487, 11, Gfx.REGULAR, Theme.DIM);
    }
}
