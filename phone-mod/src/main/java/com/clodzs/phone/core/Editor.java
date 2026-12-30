package com.clodzs.phone.core;

import java.util.List;

/** Multi-line text box with a caret, word wrap and scrolling. */
public final class Editor {
    private static final double SIZE = 16, LINE = 23;
    public String text = "";
    private int caret;
    private double scroll, blink;
    private boolean follow = true;
    private List<int[]> lines = List.of(new int[]{0, 0});
    private double ox, oy, ow, oh;
    private Gfx last;

    public void set(String s) {
        text = s;
        caret = s.length();
        scroll = 0;
        follow = true;
    }

    public void update(double dt) {
        blink += dt;
    }

    public void insert(String s) {
        StringBuilder clean = new StringBuilder();
        s.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ").codePoints()
            .filter(c -> c == '\n' || !Character.isISOControl(c)).forEach(clean::appendCodePoint);
        text = text.substring(0, caret) + clean + text.substring(caret);
        caret += clean.length();
        moved();
    }

    private void moved() {
        blink = 0;
        follow = true;
    }

    /** Several keys can arrive between two frames, so never trust the line table from the last draw. */
    private void layout() {
        if (last != null) lines = last.wrap(text, ow, SIZE, Gfx.REGULAR);
    }

    private int wordLeft() {
        int i = caret;
        while (i > 0 && Character.isWhitespace(text.charAt(i - 1))) i--;
        while (i > 0 && !Character.isWhitespace(text.charAt(i - 1))) i--;
        return i;
    }

    /** Returns true when the text changed. */
    public boolean key(int key, boolean ctrl) {
        layout();
        moved();
        switch (key) {
            case Keys.BACKSPACE -> {
                if (caret == 0) return false;
                int from = ctrl ? wordLeft() : text.offsetByCodePoints(caret, -1);
                text = text.substring(0, from) + text.substring(caret);
                caret = from;
                return true;
            }
            case Keys.DELETE -> {
                if (caret == text.length()) return false;
                text = text.substring(0, caret) + text.substring(text.offsetByCodePoints(caret, 1));
                return true;
            }
            case Keys.ENTER, Keys.NUM_ENTER -> {
                insert("\n");
                return true;
            }
            case Keys.LEFT -> caret = caret == 0 ? 0 : ctrl ? wordLeft() : text.offsetByCodePoints(caret, -1);
            case Keys.RIGHT -> caret = caret == text.length() ? caret : text.offsetByCodePoints(caret, 1);
            case Keys.HOME -> caret = lines.get(row())[0];
            case Keys.END -> caret = lineEnd(row());
            case Keys.UP -> vertical(-1);
            case Keys.DOWN -> vertical(1);
            default -> { }
        }
        return false;
    }

    private int row() {
        int r = 0;
        for (int i = 0; i < lines.size(); i++) if (lines.get(i)[0] <= caret) r = i;
        return r;
    }

    private int lineEnd(int row) {
        int[] l = lines.get(row);
        // On a wrapped line the last position belongs to the next line, so stop just before it.
        boolean wrapped = row + 1 < lines.size() && lines.get(row + 1)[0] == l[1];
        return Math.max(l[0], wrapped ? l[1] - 1 : l[1]);
    }

    private void vertical(int d) {
        int r = row(), t = r + d;
        if (t < 0 || t >= lines.size() || last == null) return;
        caret = at(t, last.width(text.substring(lines.get(r)[0], caret), SIZE, Gfx.REGULAR));
    }

    private int at(int row, double x) {
        int[] l = lines.get(row);
        int end = lineEnd(row), best = l[0];
        double gap = Double.MAX_VALUE;
        for (int i = l[0]; i <= end; i++) {
            double d = Math.abs(last.width(text.substring(l[0], i), SIZE, Gfx.REGULAR) - x);
            if (d < gap) {
                gap = d;
                best = i;
            }
        }
        if (best > 0 && best < text.length() && Character.isLowSurrogate(text.charAt(best))) best--;
        return best;
    }

    public void click(double x, double y) {
        if (last == null) return;
        layout();
        int row = (int) Math.max(0, Math.min(lines.size() - 1, (y - oy + scroll) / LINE));
        caret = at(row, x - ox);
        moved();
    }

    public void scroll(double amount) {
        follow = false;
        scroll -= amount * 40;
    }

    public void draw(Gfx g, double x, double y, double w, double h) {
        last = g;
        ox = x;
        oy = y;
        ow = w;
        oh = h;
        caret = Math.min(caret, text.length());
        lines = g.wrap(text, w, SIZE, Gfx.REGULAR);
        int r = row();
        if (follow) scroll = Math.max(Math.min(scroll, r * LINE), (r + 1) * LINE - oh);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, lines.size() * LINE - oh)));
        var clip = g.g.getClip();
        g.g.clip(new java.awt.geom.Rectangle2D.Double(ox - 4, oy, ow + 8, oh));
        for (int i = 0; i < lines.size(); i++) {
            double ly = oy + i * LINE - scroll;
            if (ly < oy - LINE || ly > oy + oh) continue;
            int[] l = lines.get(i);
            // The first line of a note doubles as its title.
            int nl = text.indexOf('\n');
            boolean title = l[1] <= (nl < 0 ? text.length() : nl) && l[0] == 0;
            g.text(text.substring(l[0], l[1]), ox, ly + LINE / 2, SIZE, Gfx.REGULAR, title ? Theme.TEXT : 0xD8D8DE);
        }
        if (blink % 1.0 < 0.55) {
            double cx = ox + g.width(text.substring(lines.get(r)[0], caret), SIZE, Gfx.REGULAR);
            g.rrect(cx - 0.5, oy + r * LINE - scroll + 2, 2, LINE - 4, 1, Theme.YELLOW);
        }
        g.g.setClip(clip);
    }
}
