package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;

/** Connect Four against the phone, or against someone sitting next to you. */
public final class ConnectFour extends App {
    private static final int COLS = 7, ROWS = 6;
    private static final double C = 45, X = (Phone.SW - COLS * C) / 2, Y = 230;
    private static final int[] ORDER = {3, 2, 4, 1, 5, 0, 6};
    private static final int[] DISC = {0, 0xF03E3E, 0xFFD43B};
    private int[] board = new int[COLS * ROWS];
    private int turn = 1, winner, hover = 3;
    /** Falling disc: cell index and height still to fall. */
    private int fall = -1;
    private double fallY, fallV, think;
    private int[] line;
    private boolean twoPlayer;
    private int wins, losses;

    public ConnectFour() {
        super("connect4", "Connect 4");
    }

    private void restart() {
        board = new int[COLS * ROWS];
        turn = 1;
        winner = 0;
        fall = -1;
        line = null;
        think = 0;
    }

    private boolean aiTurn() {
        return !twoPlayer && turn == 2 && winner == 0;
    }

    private static int landing(int[] b, int col) {
        for (int r = ROWS - 1; r >= 0; r--) if (b[r * COLS + col] == 0) return r * COLS + col;
        return -1;
    }

    private void play(int col) {
        if (col < 0 || col >= COLS || winner != 0 || fall >= 0) return;
        int at = landing(board, col);
        if (at < 0) return;
        board[at] = turn;
        fall = at;
        fallY = (at / COLS + 1.2) * C;
        fallV = 0;
        phone.sound(Host.Sound.TAP, 0.8);
    }

    private void landed() {
        fall = -1;
        phone.sound(Host.Sound.POP, 0.8);
        line = findLine(board, turn);
        if (line != null) {
            winner = turn;
            if (!twoPlayer) {
                if (winner == 1) wins++;
                else losses++;
            }
            phone.sound(winner == 1 || twoPlayer ? Host.Sound.WIN : Host.Sound.CRASH, 1);
        } else {
            boolean full = true;
            for (int c = 0; c < COLS; c++) full &= board[c] != 0;
            if (full) winner = 3;
        }
        turn = 3 - turn;
        think = 0.35;
    }

    private static int[] findLine(int[] b, int who) {
        int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        for (int i = 0; i < b.length; i++) {
            if (b[i] != who) continue;
            for (int[] d : dirs) {
                int ex = i % COLS + d[0] * 3, ey = i / COLS + d[1] * 3;
                if (ex >= COLS || ey < 0 || ey >= ROWS) continue;
                int step = d[0] + d[1] * COLS;
                if (b[i + step] == who && b[i + 2 * step] == who && b[i + 3 * step] == who) return new int[]{i, i + step, i + 2 * step, i + 3 * step};
            }
        }
        return null;
    }

    // --- opponent: alpha-beta search ---

    private int best() {
        int bestCol = -1, bestScore = Integer.MIN_VALUE;
        for (int c : ORDER) {
            int at = landing(board, c);
            if (at < 0) continue;
            board[at] = 2;
            int s = findLine(board, 2) != null ? 100000 : -search(1, 6, -1000000, 1000000);
            board[at] = 0;
            if (s > bestScore) {
                bestScore = s;
                bestCol = c;
            }
        }
        return bestCol;
    }

    private int search(int who, int depth, int alpha, int beta) {
        if (depth == 0) return rate(who) - rate(3 - who);
        boolean any = false;
        for (int c : ORDER) {
            int at = landing(board, c);
            if (at < 0) continue;
            any = true;
            board[at] = who;
            int s = findLine(board, who) != null ? 10000 + depth : -search(3 - who, depth - 1, -beta, -alpha);
            board[at] = 0;
            if (s >= beta) return s;
            alpha = Math.max(alpha, s);
        }
        return any ? alpha : 0;
    }

    /** Counts open lines of four that this side could still complete. */
    private int rate(int who) {
        int total = 0;
        int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        for (int i = 0; i < board.length; i++) for (int[] d : dirs) {
            int ex = i % COLS + d[0] * 3, ey = i / COLS + d[1] * 3;
            if (ex >= COLS || ey < 0 || ey >= ROWS) continue;
            int mine = 0;
            for (int k = 0; k < 4; k++) {
                int v = board[i + k * (d[0] + d[1] * COLS)];
                if (v == who) mine++;
                else if (v != 0) {
                    mine = -1;
                    break;
                }
            }
            if (mine > 0) total += mine * mine;
        }
        return total;
    }

    // --- input ---

    @Override
    public void update(double dt) {
        if (fall >= 0) {
            fallV += 2600 * dt;
            fallY -= fallV * dt;
            if (fallY <= 0) landed();
        } else if (aiTurn()) {
            think -= dt;
            if (think <= 0) play(best());
        }
    }

    @Override
    public void tap(double x, double y) {
        if (Gfx.in(x, y, 20, 112, Phone.SW - 40, 38)) {
            boolean two = x > Phone.SW / 2.0;
            if (two != twoPlayer) {
                twoPlayer = two;
                restart();
            }
        } else if (Gfx.in(x, y, 80, 570, Phone.SW - 160, 50)) restart();
        else if (!aiTurn() && Gfx.in(x, y, X, Y - 50, COLS * C, ROWS * C + 60)) {
            hover = (int) ((x - X) / C);
            play(hover);
        }
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        Dir d = Keys.dir(key);
        if (d == Dir.LEFT || d == Dir.RIGHT) hover = Math.floorMod(hover + d.dx, COLS);
        else if (Keys.confirm(key) || d == Dir.DOWN) {
            if (winner != 0) restart();
            else if (!aiTurn()) play(hover);
        }
        return true;
    }

    @Override
    public int fps() {
        return fall >= 0 ? 60 : 30;
    }

    @Override
    public void draw(Gfx g) {
        g.vgrad(-3, -3, Phone.SW + 6, Phone.SH + 6, 0, 0x131A3A, 0x0A0D1F);
        g.text("Connect 4", 20, 80, 28, Gfx.BOLD, Theme.TEXT);
        if (!twoPlayer) g.right(wins + " - " + losses, Phone.SW - 22, 80, 18, Gfx.SEMI, Theme.DIM);
        g.rrect(20, 112, Phone.SW - 40, 38, 12, 0x232B52);
        g.rrect(twoPlayer ? Phone.SW / 2.0 : 22, 114, Phone.SW / 2.0 - 22, 34, 10, 0x4A57A0);
        g.center("vs Phone", 96, 131, 14, Gfx.SEMI, Theme.TEXT);
        g.center("2 players", Phone.SW - 96, 131, 14, Gfx.SEMI, Theme.TEXT);
        if (winner == 0 && fall < 0 && !aiTurn()) g.circle(X + (hover + 0.5) * C, Y - 28, 17, Gfx.alpha(DISC[turn], 0.7));

        double w = COLS * C, h = ROWS * C;
        g.shadow(X - 8, Y, w + 16, h + 16, 16, 24, 0.6);
        g.rrect(X - 8, Y - 8, w + 16, h + 16, 16, 0x1C3FAA);
        g.vgrad(X - 5, Y - 5, w + 10, h + 10, 13, 0x4C7DF7, 0x2149BE);
        var clip = g.g.getClip();
        for (int i = 0; i < board.length; i++) {
            double cx = X + (i % COLS + 0.5) * C, cy = Y + (i / COLS + 0.5) * C;
            g.circle(cx, cy + 1.5, 19.5, Gfx.alpha(0xFFFFFF, 0.20));
            g.circle(cx, cy, 19.5, 0x17348F);
            g.vgrad(cx - 18, cy - 18, 36, 36, 18, 0x070F2E, 0x14265F);
            if (board[i] != 0 && i != fall) disc(g, cx, cy, board[i]);
        }
        if (fall >= 0) {
            g.g.clip(new java.awt.geom.Rectangle2D.Double(X, Y - 5, w, h + 10));
            disc(g, X + (fall % COLS + 0.5) * C, Y + (fall / COLS + 0.5) * C - Math.max(0, fallY), board[fall]);
            g.g.setClip(clip);
        }
        if (line != null) for (int i : line) g.ring(X + (i % COLS + 0.5) * C, Y + (i / COLS + 0.5) * C, 18, 4, 0xFFFFFF);

        String msg = winner == 3 ? "It's a draw" : winner != 0 ? (twoPlayer ? (winner == 1 ? "Red wins!" : "Yellow wins!") : winner == 1 ? "You win!" : "Phone wins")
            : twoPlayer ? (turn == 1 ? "Red's turn" : "Yellow's turn") : aiTurn() ? "Phone is thinking..." : "Your turn";
        g.center(msg, Phone.SW / 2.0, 540, 18, Gfx.SEMI, Theme.TEXT);
        g.button(winner != 0 ? "Play again" : "Restart", Phone.SW / 2.0, 595, 160, 42, winner != 0 ? Theme.GREEN : 0x232B52, winner != 0 ? 0x06210D : Theme.TEXT);
    }

    private static void disc(Gfx g, double x, double y, int who) {
        g.ball(x, y, 18, DISC[who]);
        g.ring(x, y, 12.5, 2, Gfx.alpha(0x000000, 0.22));
        g.ring(x, y + 1, 12.5, 1, Gfx.alpha(0xFFFFFF, 0.30));
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.vgrad(x, y, s, s, 0, 0x3B6BEF, 0x1C3FAA);
        int[] v = {0, 2, 1, 2, 1, 2, 1, 2, 1};
        for (int i = 0; i < 9; i++) g.circle(x + s * (.22 + i % 3 * .28), y + s * (.22 + i / 3 * .28), s * .11, v[i] == 0 ? 0x0E1C4D : DISC[v[i]]);
    }
}
