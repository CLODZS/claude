package com.clodzs.phone.mc;

import com.clodzs.phone.core.Phone;
import com.clodzs.phone.core.Store;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.lwjgl.system.MemoryUtil;

/** Puts the phone's picture on screen, either upright in the menu or tilted in the hand. */
final class PhoneView {
    /** Position in real window pixels. */
    record Rect(double x, double y, double w, double h) {}

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("pocketphone", "screen");
    private static final double[] OPEN = {0.70, 0.84, 0.97}, HELD = {0.48, 0.60, 0.72};

    private static final class Smooth extends DynamicTexture {
        Smooth(int w, int h) {
            super("Pocket Phone", w, h, false);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }

    private static DynamicTexture texture;
    private static int tw, th;

    private PhoneView() {}

    static Rect screenRect() {
        var w = Minecraft.getInstance().getWindow();
        // Whole pixels keep the text sharp.
        double h = Math.round(w.getHeight() * OPEN[size()]), pw = Math.round(h * Phone.W / Phone.H);
        Store.Data d = PhoneClient.phone.store.data;
        double x = (d.moved ? d.posX : 0.5) * w.getWidth() - pw / 2, y = (d.moved ? d.posY : 0.5) * w.getHeight() - h / 2;
        // May hang over the edge, but the handle at the top always stays reachable.
        x = Math.max(-pw * 0.3, Math.min(w.getWidth() - pw * 0.7, x));
        y = Math.max(0, Math.min(w.getHeight() - h * 0.12, y));
        return new Rect(Math.round(x), Math.round(y), pw, h);
    }

    /** Moves the open phone so its top left corner lands here, in window pixels. */
    static void moveTo(double x, double y) {
        var w = Minecraft.getInstance().getWindow();
        Store.Data d = PhoneClient.phone.store.data;
        Rect old = screenRect();
        d.posX = (x + old.w / 2) / w.getWidth();
        d.posY = (y + old.h / 2) / w.getHeight();
        d.moved = true;
        // Store the clamped spot, so dragging back from an edge responds right away next time.
        Rect now = screenRect();
        d.posX = (now.x + now.w / 2) / w.getWidth();
        d.posY = (now.y + now.h / 2) / w.getHeight();
    }

    private static int size() {
        return Mth.clamp(PhoneClient.phone.store.data.size, 0, 2);
    }

    private static boolean upload() {
        Phone.Frame f = PhoneClient.phone.poll();
        if (f != null) {
            if (texture == null || tw != f.w() || th != f.h()) {
                tw = f.w();
                th = f.h();
                texture = new Smooth(tw, th);
                Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
            }
            MemoryUtil.memIntBuffer(texture.getPixels().getPointer(), tw * th).put(f.pixels());
            texture.upload();
            PhoneClient.phone.recycle(f);
        }
        return texture != null;
    }

    static void drawOpen(GuiGraphicsExtractor g, double slide) {
        Rect r = screenRect();
        PhoneClient.phone.setPixelHeight((int) r.h);
        if (!upload()) return;
        float gs = Minecraft.getInstance().getWindow().getGuiScale();
        g.pose().pushMatrix();
        g.pose().scale(1 / gs, 1 / gs);
        g.pose().translate((float) r.x, (float) Math.round(r.y + slide * r.h * 0.35));
        shadow(g, (int) r.w, (int) r.h);
        blit(g, (int) r.w, (int) r.h, 0xFFFFFFFF);
        g.pose().popMatrix();
    }

    static void drawHeld(GuiGraphicsExtractor g, float partial) {
        var mc = Minecraft.getInstance();
        var w = mc.getWindow();
        double h = Math.round(w.getHeight() * HELD[size()]), pw = Math.round(h * Phone.W / Phone.H);
        // Tilted pictures blur, so draw it at double size and let the graphics card shrink it.
        PhoneClient.phone.setPixelHeight((int) h * 2);
        if (!upload() || mc.player == null) return;
        boolean left = PhoneClient.phone.store.data.leftSide;
        int side = left ? -1 : 1;
        // Lags behind your head and bobs with your steps, like anything else you hold.
        float yaw = mc.player.getViewYRot(partial) - Mth.lerp(partial, mc.player.yBobO, mc.player.yBob);
        float pitch = mc.player.getViewXRot(partial) - Mth.lerp(partial, mc.player.xBobO, mc.player.xBob);
        double walk = mc.player.walkAnimation.position(partial), amount = Math.min(1, mc.player.walkAnimation.speed(partial));
        double bobX = Math.sin(walk * 0.66) * amount * h * 0.012, bobY = Math.abs(Math.cos(walk * 0.66)) * amount * h * 0.018;
        Store.Data d = PhoneClient.phone.store.data;
        double homeX = w.getWidth() * (left ? 0.18 : 0.82), homeY = w.getHeight() * 0.94 - h * 0.5;
        if (d.moved) {
            homeX = Mth.clamp(d.posX * w.getWidth(), pw * 0.55, w.getWidth() - pw * 0.55);
            homeY = Mth.clamp(d.posY * w.getHeight(), h * 0.52, w.getHeight() - h * 0.52);
            side = homeX < w.getWidth() / 2.0 ? -1 : 1;
        }
        double cx = homeX - Mth.clamp(yaw, -30, 30) * h * 0.0016 + bobX;
        double cy = homeY + Mth.clamp(pitch, -30, 30) * h * -0.0016 + bobY;
        float gs = w.getGuiScale();
        g.pose().pushMatrix();
        g.pose().scale(1 / gs, 1 / gs);
        g.pose().translate((float) cx, (float) cy);
        g.pose().rotate((float) Math.toRadians(4 * side));
        // Slightly narrower and sheared: reads as turned towards you.
        g.pose().mul(new org.joml.Matrix3x2f(0.94f, -0.05f * side, 0, 1, 0, 0));
        g.pose().translate((float) (-pw / 2), (float) (-h / 2));
        shadow(g, (int) pw, (int) h);
        // Dark copies behind the glass give the body some thickness.
        int depth = (int) Math.max(3, h / 70);
        for (int i = depth; i > 0; i--) {
            g.pose().pushMatrix();
            g.pose().translate(-side * i, i * 0.35f);
            blit(g, (int) pw, (int) h, 0xFF26262A);
            g.pose().popMatrix();
        }
        blit(g, (int) pw, (int) h, 0xFFFFFFFF);
        g.pose().popMatrix();
    }

    private static final Identifier SHADOW = Identifier.fromNamespaceAndPath("pocketphone", "shadow");
    private static final int SW = 180, SH = 340, PAD = 40;
    private static boolean shadowReady;

    /** Soft shadow behind the phone, hollow so the camera still sees the world undimmed. */
    private static void shadow(GuiGraphicsExtractor g, int w, int h) {
        if (!shadowReady) {
            shadowReady = true;
            Smooth t = new Smooth(SW, SH);
            double r = 14, hw = SW / 2.0 - PAD, hh = SH / 2.0 - PAD;
            for (int y = 0; y < SH; y++) for (int x = 0; x < SW; x++) {
                double dx = Math.abs(x + 0.5 - SW / 2.0) - hw + r, dy = Math.abs(y + 0.5 - SH / 2.0) - hh + r;
                double d = Math.hypot(Math.max(dx, 0), Math.max(dy, 0)) + Math.min(Math.max(dx, dy), 0) - r;
                double a = d < -3 ? 0 : 0.5 * Math.pow(Math.max(0, 1 - Math.max(0, d) / (PAD - 1.0)), 2.6);
                t.getPixels().setPixel(x, y, (int) (a * 255) << 24);
            }
            t.upload();
            Minecraft.getInstance().getTextureManager().register(SHADOW, t);
        }
        int px = Math.round(w * PAD / (float) (SW - 2 * PAD)), py = Math.round(h * PAD / (float) (SH - 2 * PAD));
        g.blit(RenderPipelines.GUI_TEXTURED, SHADOW, -px, -py + h / 60, 0f, 0f, w + 2 * px, h + 2 * py, SW, SH, SW, SH, 0xFFFFFFFF);
    }

    private static void blit(GuiGraphicsExtractor g, int w, int h, int tint) {
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, 0, 0, 0f, 0f, w, h, tw, th, tw, th, tint);
    }
}
