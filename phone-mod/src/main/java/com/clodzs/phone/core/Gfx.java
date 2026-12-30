package com.clodzs.phone.core;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Small drawing helper around Java2D. Colours are 0xRRGGBB or 0xAARRGGBB; six digits means opaque. */
public final class Gfx {
    public static final int REGULAR = 0, SEMI = 1, BOLD = 2;
    private static final Font[] BASE = {load("regular"), load("semibold"), load("bold")};
    private static final Font FALLBACK = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    private static final Map<Integer, Font> FONTS = new HashMap<>();

    public final Graphics2D g;

    public Gfx(Graphics2D g) {
        this.g = g;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    private static Font load(String name) {
        try (InputStream in = Gfx.class.getResourceAsStream("/assets/pocketphone/inter/" + name + ".ttf")) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {
            return new Font(Font.SANS_SERIF, name.equals("regular") ? Font.PLAIN : Font.BOLD, 12);
        }
    }

    private static synchronized Font font(double size, int weight) {
        return FONTS.computeIfAbsent((int) Math.round(size * 4) * 4 + weight, k -> BASE[weight].deriveFont((float) size));
    }

    public static Color color(int c) {
        return (c >>> 24) == 0 ? new Color(c) : new Color(c, true);
    }

    public static int alpha(int rgb, double a) {
        return (Math.max(1, Math.min(255, (int) (a * 255))) << 24) | (rgb & 0xFFFFFF);
    }

    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    public void rect(double x, double y, double w, double h, int c) {
        g.setColor(color(c));
        g.fill(new Rectangle2D.Double(x, y, w, h));
    }

    public void rrect(double x, double y, double w, double h, double r, int c) {
        g.setColor(color(c));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2));
    }

    public void outline(double x, double y, double w, double h, double r, double t, int c) {
        g.setColor(color(c));
        g.setStroke(new BasicStroke((float) t));
        g.draw(new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2));
    }

    public void vgrad(double x, double y, double w, double h, double r, int top, int bottom) {
        gradient(new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2), x, y, x, y + h, top, bottom);
    }

    public void gradient(Shape s, double x0, double y0, double x1, double y1, int... colors) {
        float[] at = new float[colors.length];
        Color[] cs = new Color[colors.length];
        for (int i = 0; i < colors.length; i++) {
            at[i] = i / (float) (colors.length - 1);
            cs[i] = color(colors[i]);
        }
        g.setPaint(new LinearGradientPaint((float) x0, (float) y0, (float) x1, (float) y1, at, cs));
        g.fill(s);
    }

    public void circle(double cx, double cy, double r, int c) {
        oval(cx, cy, r, r, c);
    }

    public void oval(double cx, double cy, double rx, double ry, int c) {
        g.setColor(color(c));
        g.fill(new Ellipse2D.Double(cx - rx, cy - ry, rx * 2, ry * 2));
    }

    public void ring(double cx, double cy, double r, double t, int c) {
        g.setColor(color(c));
        g.setStroke(new BasicStroke((float) t));
        g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
    }

    public void line(double x0, double y0, double x1, double y1, double t, int c) {
        g.setColor(color(c));
        g.setStroke(new BasicStroke((float) t, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(x0, y0, x1, y1));
    }

    /** Filled polygon from x,y pairs. */
    public void poly(int c, double... p) {
        g.setColor(color(c));
        g.fill(path(true, p));
    }

    public void stroke(double t, int c, double... p) {
        g.setColor(color(c));
        g.setStroke(new BasicStroke((float) t, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path(false, p));
    }

    public static Path2D path(boolean close, double... p) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) s.lineTo(p[i], p[i + 1]);
        if (close) s.closePath();
        return s;
    }

    /** Polygon with a colour fade from one point to another. */
    public void polyGrad(double x0, double y0, double x1, double y1, int from, int to, double... p) {
        if (Math.abs(x0 - x1) + Math.abs(y0 - y1) < 0.5) poly(from, p);
        else gradient(path(true, p), x0, y0, x1, y1, from, to);
    }

    /** Soft round light. */
    public void glow(double cx, double cy, double r, int c, double strength) {
        g.setPaint(new java.awt.RadialGradientPaint((float) cx, (float) cy, (float) r, new float[]{0, 0.35f, 1},
            new Color[]{color(alpha(c, strength)), color(alpha(c, strength * 0.42)), new Color(c >> 16 & 255, c >> 8 & 255, c & 255, 0)}));
        g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
    }

    /** Shiny sphere or disc, lit from the top left. */
    public void ball(double cx, double cy, double r, int c) {
        if (r < 0.6) return;
        if (r < 4.5) {
            circle(cx, cy, r, c);
            return;
        }
        g.setPaint(new java.awt.RadialGradientPaint((float) (cx - r * 0.3), (float) (cy - r * 0.4), (float) (r * 1.5), new float[]{0, 0.55f, 1},
            new Color[]{color(mix(c, 0xFFFFFF, 0.45)), color(c), color(mix(c, 0, 0.4))}));
        g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
    }

    /** Cheap blurred drop shadow for rounded boxes. */
    public void shadow(double x, double y, double w, double h, double r, double blur, double strength) {
        int n = 5;
        for (int i = 0; i < n; i++) {
            double s = blur * (1 - 2.0 * i / (n - 1)) * 0.5;
            rrect(x - s, y - s, w + 2 * s, h + 2 * s, Math.max(1, r + s), alpha(0x000000, strength / n));
        }
    }

    public void image(BufferedImage img, double x, double y, double w, double h) {
        var old = g.getTransform();
        g.translate(x, y);
        g.scale(w / img.getWidth(), h / img.getHeight());
        g.drawImage(img, 0, 0, null);
        g.setTransform(old);
    }

    /** Fills the box with the image, cropping whatever does not fit, with rounded corners. */
    public void cover(BufferedImage img, double x, double y, double w, double h, double r) {
        Shape old = g.getClip();
        g.clip(new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2));
        double s = Math.max(w / img.getWidth(), h / img.getHeight());
        double iw = img.getWidth() * s, ih = img.getHeight() * s;
        image(img, x + (w - iw) / 2, y + (h - ih) / 2, iw, ih);
        g.setClip(old);
    }

    // --- text (y is the vertical centre of the line, which makes layout much easier) ---

    private Font pick(String s, double size, int weight) {
        Font f = font(size, weight);
        return f.canDisplayUpTo(s) < 0 ? f : FALLBACK.deriveFont(weight == REGULAR ? Font.PLAIN : Font.BOLD, (float) size);
    }

    public double width(String s, double size, int weight) {
        return pick(s, size, weight).getStringBounds(s, g.getFontRenderContext()).getWidth();
    }

    public void text(String s, double x, double y, double size, int weight, int c) {
        if (s.isEmpty()) return;
        g.setFont(pick(s, size, weight));
        g.setColor(color(c));
        FontMetrics m = g.getFontMetrics();
        g.drawString(s, (float) x, (float) (y + (m.getAscent() - m.getDescent()) / 2.0 - size * 0.06));
    }

    public void center(String s, double cx, double y, double size, int weight, int c) {
        text(s, cx - width(s, size, weight) / 2, y, size, weight, c);
    }

    public void right(String s, double x, double y, double size, int weight, int c) {
        text(s, x - width(s, size, weight), y, size, weight, c);
    }

    public String fit(String s, double max, double size, int weight) {
        if (width(s, size, weight) <= max) return s;
        while (!s.isEmpty() && width(s + "…", size, weight) > max) s = s.substring(0, s.length() - 1);
        return s.stripTrailing() + "…";
    }

    /** Word wrap. Each entry is {start, end} into the string; newlines are not part of any line. */
    public List<int[]> wrap(String s, double max, double size, int weight) {
        List<int[]> out = new ArrayList<>();
        int start = 0;
        while (true) {
            int nl = s.indexOf('\n', start);
            int end = nl < 0 ? s.length() : nl;
            int from = start;
            while (true) {
                int to = end;
                if (width(s.substring(from, end), size, weight) > max) {
                    int lo = from + 1, hi = end;
                    while (lo < hi) {
                        int mid = (lo + hi + 1) / 2;
                        if (width(s.substring(from, mid), size, weight) <= max) lo = mid;
                        else hi = mid - 1;
                    }
                    int space = s.lastIndexOf(' ', lo - 1);
                    to = space > from ? space + 1 : lo;
                }
                out.add(new int[]{from, to});
                if (to >= end) break;
                from = to;
            }
            if (nl < 0) return out;
            start = nl + 1;
        }
    }

    public void paragraph(String s, double x, double y, double max, double size, int c, boolean centered) {
        for (int[] l : wrap(s, max, size, REGULAR)) {
            String t = s.substring(l[0], l[1]).stripTrailing();
            if (centered) center(t, x, y, size, REGULAR, c);
            else text(t, x, y, size, REGULAR, c);
            y += size * 1.4;
        }
    }

    /** Pill button centred at cx, cy. */
    public void button(String s, double cx, double cy, double w, double h, int bg, int fg) {
        vgrad(cx - w / 2, cy - h / 2, w, h, h / 2, mix(bg, 0xFFFFFF, 0.16), mix(bg, 0, 0.10));
        outline(cx - w / 2 + 0.5, cy - h / 2 + 0.5, w - 1, h - 1, h / 2 - 0.5, 1, alpha(0xFFFFFF, 0.18));
        center(s, cx, cy, h * 0.36, SEMI, fg);
    }

    public static boolean in(double px, double py, double x, double y, double w, double h) {
        return px >= x && py >= y && px < x + w && py < y + h;
    }
}
