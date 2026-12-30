package com.clodzs.phone.mc;

import com.clodzs.phone.core.Phone;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The phone up close: mouse and keyboard go to the phone. */
public final class PhoneScreen extends Screen {
    private final long opened = System.nanoTime();
    private boolean pressed, moving;
    private double grabX, grabY;

    public PhoneScreen() {
        super(Component.translatable("key.category.pocketphone.keys"));
    }

    @Override
    public void added() {
        super.added();
        PhoneClient.phone.setMode(Phone.Mode.OPEN);
    }

    @Override
    public void removed() {
        super.removed();
        if (PhoneClient.phone.mode() == Phone.Mode.OPEN) PhoneClient.phone.setMode(Phone.Mode.HIDDEN);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        // No blur or dimming: you can still see what is going on around you.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        double t = Math.min(1, (System.nanoTime() - opened) / 1.8e8);
        PhoneView.drawOpen(g, Math.pow(1 - t, 3));
    }

    private double[] toPhone(double x, double y) {
        PhoneView.Rect r = PhoneView.screenRect();
        double gs = minecraft.getWindow().getGuiScale();
        return new double[]{(x * gs - r.x()) * Phone.W / r.w(), (y * gs - r.y()) * Phone.H / r.h()};
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubled) {
        for (var k : PhoneClient.CLOSERS) {
            if (k.matchesMouse(e)) {
                PhoneClient.fromScreen(k);
                return true;
            }
        }
        if (e.button() == 1) PhoneClient.phone.back();
        if (e.button() != 0) return true;
        double[] p = toPhone(e.x(), e.y());
        if (p[0] < 0 || p[1] < 0 || p[0] > Phone.W || p[1] > Phone.H) return true;
        // The top bar and the frame move the phone; everything else belongs to the app.
        if (p[1] < Phone.BEZEL + 34 || p[1] < Phone.H - Phone.BEZEL - 26 && (p[0] < Phone.BEZEL || p[0] > Phone.W - Phone.BEZEL)) {
            PhoneView.Rect r = PhoneView.screenRect();
            double gs = minecraft.getWindow().getGuiScale();
            moving = true;
            grabX = e.x() * gs - r.x();
            grabY = e.y() * gs - r.y();
            return true;
        }
        pressed = true;
        PhoneClient.phone.press(p[0], p[1]);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (moving) {
            double gs = minecraft.getWindow().getGuiScale();
            PhoneView.moveTo(e.x() * gs - grabX, e.y() * gs - grabY);
            return true;
        }
        double[] p = toPhone(e.x(), e.y());
        if (pressed) PhoneClient.phone.drag(p[0], p[1]);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (moving && e.button() == 0) {
            moving = false;
            PhoneClient.phone.run(PhoneClient.phone.store::touch);
            return true;
        }
        if (!pressed || e.button() != 0) return true;
        pressed = false;
        double[] p = toPhone(e.x(), e.y());
        PhoneClient.phone.release(p[0], p[1]);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        PhoneClient.phone.scroll(v);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.isEscape()) {
            onClose();
            return true;
        }
        if (!PhoneClient.phone.typing()) {
            for (var k : PhoneClient.CLOSERS) {
                if (k.matches(e)) {
                    PhoneClient.fromScreen(k);
                    return true;
                }
            }
        }
        PhoneClient.phone.key(e.key(), e.hasControlDownWithQuirk());
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        PhoneClient.phone.type(e.codepointAsString());
        return true;
    }
}
