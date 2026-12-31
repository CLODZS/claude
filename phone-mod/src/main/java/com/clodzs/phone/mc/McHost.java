package com.clodzs.phone.mc;

import com.clodzs.phone.apps.Camera;
import com.clodzs.phone.core.Host;
import com.clodzs.phone.core.Phone;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;

/** Connects the phone to the running game. The phone thread calls in; everything here hops to the game thread. */
final class McHost implements Host {
    private record Shot(Path file, Runnable done) {}

    private final Minecraft mc = Minecraft.getInstance();
    private volatile Info info = Info.NONE;
    private volatile Shot shot;
    private boolean selfie;
    private volatile String keys = "";

    void tick() {
        keys = PhoneClient.name(PhoneClient.TOGGLE) + ", " + PhoneClient.name(PhoneClient.HOLD) + ", " + PhoneClient.name(PhoneClient.NOTE);
        var level = mc.level;
        var player = mc.player;
        if (level == null || player == null) {
            info = new Info(false, 0, 0, 0, "", 0, 0, mc.getFps(), 0, "", "");
            return;
        }
        var connection = mc.getConnection();
        var entry = connection == null ? null : connection.getPlayerInfo(player.getUUID());
        var server = mc.getCurrentServer();
        long time = level.getOverworldClockTime();
        // Minecraft days start at 6:00.
        int minute = (int) ((Math.floorMod(time, 24000L) * 60 / 1000 + 360) % 1440);
        String dim = switch (level.dimension().identifier().getPath()) {
            case "overworld" -> "Overworld";
            case "the_nether" -> "Nether";
            case "the_end" -> "The End";
            default -> level.dimension().identifier().getPath();
        };
        info = new Info(true, player.getBlockX(), player.getBlockY(), player.getBlockZ(), dim, time / 24000, minute, mc.getFps(),
            entry == null ? 0 : entry.getLatency(), player.getName().getString(), server == null ? "Singleplayer" : server.name);
    }

    @Override
    public Info info() {
        return info;
    }

    @Override
    public void sound(Sound s, float pitch) {
        mc.execute(() -> mc.getSoundManager().play(switch (s) {
            case TAP -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), pitch, 0.35f);
            case COIN -> SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, pitch, 0.2f);
            case JUMP -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), pitch, 0.25f);
            case CRASH -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), pitch * 0.6f, 0.8f);
            case WIN -> SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, pitch, 0.5f);
            case SHUTTER -> SimpleSoundInstance.forUI(SoundEvents.SPYGLASS_USE, pitch, 1f);
            case ALARM -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, 1f);
            case POP -> SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP, pitch, 0.5f);
            case WHOOSH -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_SNARE.value(), Math.min(2, pitch), 0.12f);
        }));
    }

    @Override
    public void notify(String title, String text) {
        mc.execute(() -> SystemToast.add(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
            Component.literal(title), Component.literal(text)));
    }

    @Override
    public void takePhoto(Path file, Runnable done) {
        shot = new Shot(file, done);
    }

    /** Called right after the world is drawn, before the HUD and the phone, so neither ends up in the photo. */
    void afterWorld() {
        Shot s = shot;
        if (s == null) return;
        shot = null;
        PhoneView.Rect r = PhoneView.screenRect();
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> Util.ioPool().execute(() -> {
            try (img; NativeImage out = crop(img, r)) {
                Files.createDirectories(s.file.getParent());
                out.writeToFile(s.file);
            } catch (Exception e) {
                System.err.println("[PocketPhone] Could not save photo: " + e);
            } finally {
                s.done.run();
            }
        }));
    }

    private static NativeImage crop(NativeImage img, PhoneView.Rect r) {
        double k = r.h() / Phone.H;
        double left = r.x() + (Phone.BEZEL + Camera.VX) * k, top = r.y() + (Phone.BEZEL + Camera.VY) * k;
        // A phone hanging over the window edge only photographs the part that is on screen.
        int x = clamp((int) Math.round(left), img.getWidth() - 1), y = clamp((int) Math.round(top), img.getHeight() - 1);
        int w = Math.max(1, clamp((int) Math.round(left + Camera.VW * k), img.getWidth()) - x);
        int h = Math.max(1, clamp((int) Math.round(top + Camera.VH * k), img.getHeight()) - y);
        NativeImage out = new NativeImage(w, h, false);
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) out.setPixel(i, j, img.getPixel(x + i, y + j) | 0xFF000000);
        return out;
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }

    @Override
    public void look(double dx, double dy) {
        mc.execute(() -> {
            if (mc.player != null) mc.player.turn(dx, selfie ? -dy : dy);
        });
    }

    @Override
    public void selfie(boolean on) {
        mc.execute(() -> {
            // Only undo the camera angle if the phone was the one that changed it.
            if (on) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            else if (selfie) mc.options.setCameraType(CameraType.FIRST_PERSON);
            selfie = on;
        });
    }

    @Override
    public String keys() {
        return keys;
    }

    @Override
    public void fixKeys() {
        mc.execute(() -> {
            PhoneClient.fixKeys(mc, true);
            notify("Phone keys checked", "Open, hold, note: " + PhoneClient.name(PhoneClient.TOGGLE) + ", "
                + PhoneClient.name(PhoneClient.HOLD) + ", " + PhoneClient.name(PhoneClient.NOTE));
        });
    }

    @Override
    public void copy(String text) {
        mc.execute(() -> mc.keyboardHandler.setClipboard(text));
    }

    @Override
    public void paste(Consumer<String> result) {
        mc.execute(() -> result.accept(mc.keyboardHandler.getClipboard()));
    }
}
