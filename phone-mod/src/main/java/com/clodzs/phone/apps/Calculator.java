package com.clodzs.phone.apps;

import com.clodzs.phone.core.*;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Pocket calculator that also tells you the answer in stacks of 64. */
public final class Calculator extends App {
    private static final String[] KEYS = {"C", "±", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "-", "1", "2", "3", "+", "0", ".", "⌫", "="};
    private static final MathContext MC = new MathContext(14, RoundingMode.HALF_UP);
    private String entry = "0", history = "";
    private BigDecimal held;
    private String op;
    private boolean fresh = true;
    private int lit = -1;
    private double litTime;

    public Calculator() {
        super("calc", "Calculator");
    }

    private void reset(String shown) {
        entry = shown;
        history = "";
        held = null;
        op = null;
        fresh = true;
    }

    private void input(String k) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(k)) {
            lit = i;
            litTime = 0.12;
        }
        if (entry.equals("Error")) reset("0");
        switch (k) {
            case "C" -> reset("0");
            case "⌫" -> {
                if (fresh) entry = "0";
                else entry = entry.length() > (entry.startsWith("-") ? 2 : 1) ? entry.substring(0, entry.length() - 1) : "0";
                fresh = entry.equals("0");
            }
            case "±" -> {
                if (!entry.equals("0")) entry = entry.startsWith("-") ? entry.substring(1) : "-" + entry;
            }
            case "%" -> {
                entry = plain(new BigDecimal(entry).movePointLeft(2));
                fresh = true;
            }
            case "+", "-", "×", "÷" -> {
                // Pressing an operator twice just swaps it.
                if (op != null && !fresh && !apply()) return;
                held = new BigDecimal(entry);
                op = k;
                history = entry + " " + k;
                fresh = true;
            }
            case "=" -> {
                if (op == null) return;
                String h = history + " " + entry + " =";
                if (apply()) {
                    history = h;
                    op = null;
                    held = null;
                    fresh = true;
                }
            }
            case "." -> {
                if (fresh) entry = "0.";
                else if (!entry.contains(".")) entry += ".";
                fresh = false;
            }
            default -> {
                if (op == null && fresh) history = "";
                if (fresh || entry.equals("0")) entry = k;
                else if (entry.length() < 13) entry += k;
                fresh = false;
            }
        }
    }

    private boolean apply() {
        BigDecimal b = new BigDecimal(entry);
        if (op.equals("÷") && b.signum() == 0) {
            reset("Error");
            return false;
        }
        BigDecimal r = switch (op) {
            case "+" -> held.add(b, MC);
            case "-" -> held.subtract(b, MC);
            case "×" -> held.multiply(b, MC);
            default -> held.divide(b, MC);
        };
        entry = plain(r);
        return true;
    }

    private static String plain(BigDecimal v) {
        if (v.signum() == 0) return "0";
        v = v.round(new MathContext(12)).stripTrailingZeros();
        String s = v.toPlainString();
        return s.length() > 15 ? v.toString() : s;
    }

    /** "3 stacks + 8" for whole positive numbers of at least one stack. */
    private String stacks() {
        try {
            long n = new BigDecimal(entry).longValueExact();
            if (n < 64) return "";
            long st = n / 64, rest = n % 64;
            String out = st + (st == 1 ? " stack" : " stacks") + (rest > 0 ? " + " + rest : "");
            return st >= 27 ? out + String.format("  (%.1f chests)", n / 1728.0) : out;
        } catch (ArithmeticException | NumberFormatException e) {
            return "";
        }
    }

    @Override
    public void tap(double x, double y) {
        int col = (int) ((x - 13) / 79), row = (int) ((y - 296) / 79);
        if (y >= 296 && x >= 13 && col < 4 && row < 5) {
            phone.sound(Host.Sound.TAP, 1.5);
            input(KEYS[row * 4 + col]);
        }
    }

    @Override
    public void type(String s) {
        String k = switch (s) {
            case "*", "x" -> "×";
            case "/" -> "÷";
            case "," -> ".";
            case "c", "C" -> "C";
            default -> s;
        };
        if (k.length() == 1 && "0123456789.+-×÷=%C".contains(k)) input(k);
    }

    @Override
    public boolean key(int key, boolean ctrl) {
        if (key == Keys.ENTER || key == Keys.NUM_ENTER) input("=");
        else if (key == Keys.BACKSPACE) input("⌫");
        else if (key == Keys.DELETE) input("C");
        else if (ctrl && key == Keys.C) phone.host.copy(entry);
        return true;
    }

    @Override
    public void update(double dt) {
        litTime -= dt;
    }

    @Override
    public void draw(Gfx g) {
        g.rect(-3, -3, Phone.SW + 6, Phone.SH + 6, Theme.BG);
        g.right(g.fit(history, Phone.SW - 48, 16, Gfx.REGULAR), Phone.SW - 24, 130, 16, Gfx.REGULAR, Theme.DIM);
        double size = 60;
        while (size > 18 && g.width(entry, size, Gfx.SEMI) > Phone.SW - 48) size -= 2;
        g.right(entry, Phone.SW - 24, 188, size, Gfx.SEMI, Theme.TEXT);
        g.right(stacks(), Phone.SW - 24, 244, 15, Gfx.SEMI, Theme.GREEN);
        for (int i = 0; i < KEYS.length; i++) {
            double cx = 13 + i % 4 * 79 + 39.5, cy = 296 + i / 4 * 79 + 39.5;
            boolean action = i % 4 == 3, top = i < 3, armed = action && op != null && fresh && KEYS[i].equals(op);
            int bg = armed ? 0xFFFFFF : action ? Theme.ORANGE : top ? 0xA5A5AA : 0x333336;
            if (i == lit && litTime > 0) bg = Gfx.mix(bg, 0xFFFFFF, 0.35);
            int fg = armed ? Theme.ORANGE : top ? 0x000000 : 0xFFFFFF;
            g.circle(cx, cy, 36, bg);
            if (KEYS[i].equals("⌫")) {
                g.stroke(2.2, fg, cx - 14, cy, cx - 6, cy - 9, cx + 13, cy - 9, cx + 13, cy + 9, cx - 6, cy + 9, cx - 14, cy);
                g.line(cx - 1, cy - 4, cx + 7, cy + 4, 2.2, fg);
                g.line(cx + 7, cy - 4, cx - 1, cy + 4, 2.2, fg);
            } else g.center(KEYS[i], cx, cy, 28, Gfx.SEMI, fg);
        }
    }

    @Override
    public void icon(Gfx g, double x, double y, double s) {
        g.rect(x, y, s, s, 0x1C1C1E);
        g.rrect(x + s * .16, y + s * .14, s * .68, s * .2, s * .05, 0x4A4A4E);
        for (int i = 0; i < 9; i++) g.circle(x + s * (.25 + i % 3 * .25), y + s * (.47 + i / 3 * .18), s * .07, i % 3 == 2 ? Theme.ORANGE : 0xA5A5AA);
    }
}
