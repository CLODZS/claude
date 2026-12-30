package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class Notes extends App {
    private static final double ROW = 74, LIST_TOP = 118;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM, H:mm");
    private final Editor editor = new Editor();
    private Store.Note open;
    private double scroll, dragFrom, dragScroll, confirm, copied;

    public Notes() {
        super("notes", "Notes");
    }

    private List<Store.Note> notes() {
        return phone.store.data.notes;
    }

    public void create() {
        close();
        open = new Store.Note();
        open.edited = System.currentTimeMillis();
        notes().add(0, open);
        editor.set("");
        confirm = 0;
    }

    private void edit(Store.Note n) {
        open = n;
        editor.set(n.text);
        confirm = 0;
    }

    private void close() {
        if (open != null && open.text.isBlank()) notes().remove(open);
        if (open != null) phone.store.touch();
        open = null;
        notes().sort((a, b) -> Long.compare(b.edited, a.edited));
    }

    private void changed() {
        open.text = editor.text;
        open.edited = System.currentTimeMillis();
        phone.store.touch();
    }

    @Override
    public void onPause() {
        if (open != null) phone.store.touch();
        phone.store.save();
    }

    @Override
    public boolean typing() {
        return open != null;
    }

    @Override
    public boolean back() {
        if (open == null) return false;
        close();
        return true;
    }

    @Override
    public void type(String s) {
        if (open == null) return;
        editor.insert(s);
        changed();
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        if (open == null) {
            if (key == Keys.ENTER) create();
            return true;
        }
        if (ctrl && key == Keys.V) {
            Store.Note target = open;
            phone.host.paste(s -> phone.run(() -> {
                if (open == target) type(s);
            }));
        } else if (ctrl && key == Keys.C) copy();
        else if (editor.key(key, ctrl)) changed();
        return true;
    }

    private void copy() {
        phone.host.copy(open.text);
        copied = 1.5;
    }

    @Override
    public void update(double dt) {
        editor.update(dt);
        confirm = Math.max(0, confirm - dt);
        copied = Math.max(0, copied - dt);
    }

    @Override
    public void scroll(double a) {
        if (open != null) editor.scroll(a);
        else scroll -= a * 40;
    }

    @Override
    public void press(double x, double y) {
        dragFrom = y;
        dragScroll = scroll;
    }

    @Override
    public void drag(double x, double y) {
        if (open == null) scroll = dragScroll - (y - dragFrom);
    }

    @Override
    public void tap(double x, double y) {
        if (open == null) {
            if (Math.hypot(x - (Phone.SW - 44), y - (Phone.BOTTOM - 40)) < 32) create();
            else if (y > LIST_TOP) {
                int i = (int) ((y - LIST_TOP + scroll) / ROW);
                if (i >= 0 && i < notes().size()) edit(notes().get(i));
            }
            return;
        }
        if (y < 96) {
            if (x < 90) close();
            else if (x > Phone.SW - 60) {
                // Two taps, so a stray click never deletes a note.
                if (confirm > 0) {
                    notes().remove(open);
                    open = null;
                    phone.store.touch();
                } else confirm = 2.5;
            } else if (x > Phone.SW - 105) copy();
        } else if (y > Phone.BOTTOM - 50) {
            Host.Info i = phone.host.info();
            if (x < Phone.SW / 2.0) {
                if (i.inWorld()) type(i.x() + ", " + i.y() + ", " + i.z() + " (" + i.dimension() + ")");
            } else if (!i.place().isEmpty()) type(i.place());
        } else editor.click(x, y);
    }

    private static String title(Store.Note n) {
        String t = n.text.strip();
        return t.isEmpty() ? "New note" : t.lines().findFirst().orElse("").strip();
    }

    @Override
    public void draw(Gfx g) {
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, Theme.BG);
        if (open == null) drawList(g);
        else drawEditor(g);
    }

    private void drawList(Gfx g) {
        List<Store.Note> all = notes();
        scroll = Math.max(0, Math.min(scroll, all.size() * ROW + 80 - (Phone.BOTTOM - LIST_TOP)));
        if (all.isEmpty()) {
            g.center("No notes yet", Phone.SW / 2.0, 330, 18, Gfx.SEMI, Theme.TEXT);
            g.paragraph("Save coordinates, trades, plans or anything else you want to remember.", Phone.SW / 2.0, 360, 240, 13.5, Theme.DIM, true);
        }
        for (int i = 0; i < all.size(); i++) {
            double y = LIST_TOP + i * ROW - scroll;
            if (y < LIST_TOP - ROW || y > Phone.SH) continue;
            Store.Note n = all.get(i);
            String t = title(n), rest = n.text.strip();
            rest = rest.length() > t.length() ? rest.substring(t.length()).strip().replace('\n', ' ') : "No more text";
            if (rest.length() > 80) rest = rest.substring(0, 80);
            if (t.length() > 80) t = t.substring(0, 80);
            g.rrect(16, y, Phone.SW - 32, ROW - 8, 14, Theme.CARD);
            g.text(g.fit(t, Phone.SW - 64, 16, Gfx.SEMI), 32, y + 22, 16, Gfx.SEMI, Theme.TEXT);
            String when = DATE.format(Instant.ofEpochMilli(n.edited).atZone(ZoneId.systemDefault()));
            g.text(when, 32, y + 45, 12, Gfx.SEMI, Theme.YELLOW);
            double w = g.width(when, 12, Gfx.SEMI) + 10;
            g.text(g.fit(rest, Phone.SW - 64 - w, 12, Gfx.REGULAR), 32 + w, y + 45, 12, Gfx.REGULAR, Theme.DIM);
        }
        g.rect(-3, -3, Phone.SW + 6, LIST_TOP - 2, Theme.BG);
        g.text("Notes", 20, 84, 32, Gfx.BOLD, Theme.TEXT);
        double cx = Phone.SW - 44, cy = Phone.BOTTOM - 40;
        g.circle(cx, cy, 27, Theme.YELLOW);
        g.line(cx - 10, cy, cx + 10, cy, 3.5, 0x000000);
        g.line(cx, cy - 10, cx, cy + 10, 3.5, 0x000000);
    }

    private void drawEditor(Gfx g) {
        g.stroke(3, Theme.YELLOW, 27, 66, 19, 74, 27, 82);
        g.text("Notes", 34, 74, 16, Gfx.REGULAR, Theme.YELLOW);
        double tx = Phone.SW - 32;
        if (confirm > 0) g.right("Delete?", Phone.SW - 18, 74, 15, Gfx.SEMI, Theme.RED);
        else {
            g.outline(tx - 7, 69, 14, 14, 2.5, 2, Theme.YELLOW);
            g.line(tx - 10, 66, tx + 10, 66, 2, Theme.YELLOW);
            g.line(tx - 3, 63, tx + 3, 63, 2, Theme.YELLOW);
            if (copied > 0) g.right("Copied", tx - 24, 74, 13, Gfx.SEMI, Theme.GREEN);
            else {
                g.outline(tx - 56, 64, 11, 14, 2.5, 2, Theme.YELLOW);
                g.outline(tx - 51, 69, 11, 14, 2.5, 2, Theme.YELLOW);
            }
        }
        if (editor.text.isEmpty()) g.text("Start typing...", 24, 118, 16, Gfx.REGULAR, 0x5A5A60);
        editor.draw(g, 22, 106, Phone.SW - 44, Phone.BOTTOM - 60 - 106);
        double y = Phone.BOTTOM - 44;
        g.rrect(18, y, Phone.SW / 2.0 - 24, 34, 12, Theme.CARD2);
        g.rrect(Phone.SW / 2.0 + 6, y, Phone.SW / 2.0 - 24, 34, 12, Theme.CARD2);
        g.center("+ My coords", Phone.SW / 4.0 + 6, y + 17, 13, Gfx.SEMI, Theme.TEXT);
        g.center("+ Server name", Phone.SW * 0.75 - 6, y + 17, 13, Gfx.SEMI, Theme.TEXT);
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.rect(x, y, s, s, 0xFFFDF5);
        g.vgrad(x, y, s, s * .27, 0, 0xFFD84D, 0xF7B500);
        for (int i = 0; i < 3; i++) g.line(x + s * .18, y + s * (.44 + i * .17), x + s * (i == 2 ? .58 : .82), y + s * (.44 + i * .17), s * .035, 0xB9B4A6);
    }
}
