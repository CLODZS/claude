package com.clodzs.phone.mc;

import com.clodzs.phone.core.Phone;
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
    private static final double[] OPEN = {0.66, 0.80, 0.95}, HELD = {0.44, 0.54, 0.66};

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
        return new Rect(Math.round((w.getWidth() - pw) / 2), Math.round((w.getHeight() - h) / 2), pw, h);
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
        blit(g, (int) r.w, (int) r.h, 0xFFFFFFFF);
        g.pose().popMatrix();
    }

    static void drawHeld(GuiGraphicsExtractor g, float partial) {
        var mc = Minecraft.getInstance();
        var w = mc.getWindow();
        double h = Math.round(w.getHeight() * HELD[size()]), pw = Math.round(h * Phone.W / Phone.H);
        PhoneClient.phone.setPixelHeight((int) h);
        if (!upload() || mc.player == null) return;
        boolean left = PhoneClient.phone.store.data.leftSide;
        int side = left ? -1 : 1;
        // Lags behind your head and bobs with your steps, like anything else you hold.
        float yaw = mc.player.getViewYRot(partial) - Mth.lerp(partial, mc.player.yBobO, mc.player.yBob);
        float pitch = mc.player.getViewXRot(partial) - Mth.lerp(partial, mc.player.xBobO, mc.player.xBob);
        double walk = mc.player.walkAnimation.position(partial), amount = Math.min(1, mc.player.walkAnimation.speed(partial));
        double bobX = Math.sin(walk * 0.66) * amount * h * 0.012, bobY = Math.abs(Math.cos(walk * 0.66)) * amount * h * 0.018;
        double cx = w.getWidth() * (left ? 0.18 : 0.82) - Mth.clamp(yaw, -30, 30) * h * 0.0016 + bobX;
        double cy = w.getHeight() - h * 0.5 - w.getHeight() * 0.06 + Mth.clamp(pitch, -30, 30) * h * -0.0016 + bobY;
        float gs = w.getGuiScale();
        g.pose().pushMatrix();
        g.pose().scale(1 / gs, 1 / gs);
        g.pose().translate((float) cx, (float) cy);
        g.pose().rotate((float) Math.toRadians(4 * side));
        // Slightly narrower and sheared: reads as turned towards you.
        g.pose().mul(new org.joml.Matrix3x2f(0.94f, -0.05f * side, 0, 1, 0, 0));
        g.pose().translate((float) (-pw / 2), (float) (-h / 2));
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

    private static void blit(GuiGraphicsExtractor g, int w, int h, int tint) {
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, 0, 0, 0f, 0f, w, h, tw, th, tw, th, tint);
    }
}
