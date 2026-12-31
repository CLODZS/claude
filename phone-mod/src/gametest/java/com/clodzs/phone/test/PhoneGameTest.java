package com.clodzs.phone.test;

import com.clodzs.phone.core.Keys;
import com.clodzs.phone.core.Phone;
import com.clodzs.phone.mc.PhoneClient;
import com.clodzs.phone.mc.PhoneScreen;
import java.nio.file.Files;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;

/** Uses the phone inside a real Minecraft client, through the real keybinds and mouse. */
public final class PhoneGameTest implements FabricClientGameTest {
    private ClientGameTestContext c;

    private void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("[phone test] ok: " + what);
    }

    /** Clicks a spot given in phone screen units, medium size. */
    private void click(double x, double y) {
        int[] win = c.computeOnClient(mc -> new int[]{mc.getWindow().getWidth(), mc.getWindow().getHeight(), mc.getWindow().getScreenWidth()});
        double h = Math.round(win[1] * 0.84), w = Math.round(h * Phone.W / Phone.H), k = h / Phone.H, dpi = win[2] / (double) win[0];
        c.getInput().setCursorPos((Math.round((win[0] - w) / 2) + (x + Phone.BEZEL) * k) * dpi, (Math.round((win[1] - h) / 2) + (y + Phone.BEZEL) * k) * dpi);
        c.waitTick();
        c.getInput().pressMouse(0);
        c.waitTicks(10);
    }

    private boolean open() {
        return c.computeOnClient(mc -> mc.gui.screen() instanceof PhoneScreen);
    }

    private int slot() {
        return c.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
    }

    private String video() {
        try {
            var web = (com.clodzs.phone.web.Browser) RunnerBot.get(PhoneClient.phone.app("shorts"), "web");
            return ShortsTest.eval(web, "location.hash");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** Needs a browser: set POCKETPHONE_TEST_BROWSER to its path. */
    private void shorts() {
        c.getInput().scroll(-1);
        c.waitTicks(2);
        check(slot() == 1, "without the phone the wheel changes the hotbar slot");
        String browser = System.getenv("POCKETPHONE_TEST_BROWSER");
        if (browser == null) return;
        try {
            var page = Files.createTempFile("feed", ".html");
            Files.writeString(page, ShortsTest.PAGE);
            System.setProperty("pocketphone.shortsUrl", page.toUri().toString());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        System.setProperty("pocketphone.browserArgs", "--no-sandbox");
        PhoneClient.phone.store.data.browserPath = browser;
        PhoneClient.phone.store.data.moved = false;
        c.getInput().pressKey(PhoneClient.HOLD);
        PhoneClient.phone.launch("shorts");
        c.waitTicks(100);
        double from = c.computeOnClient(mc -> mc.player.getZ());
        c.getInput().holdKey(o -> o.keyUp);
        c.getInput().scroll(-1);
        c.waitTicks(40);
        check(video().equals("#1") && slot() == 1, "holding Shorts, the wheel plays the next video and leaves the hotbar alone " + video() + " " + slot());
        c.takeScreenshot("9-shorts-walking");
        c.getInput().releaseKey(o -> o.keyUp);
        check(Math.abs(c.computeOnClient(mc -> mc.player.getZ()) - from) > 3, "you can walk at the same time");
        c.getInput().scroll(1);
        c.waitTicks(40);
        check(!video().equals("#1") && slot() == 1, "scrolling up goes back a video");
        c.getInput().holdKey(com.mojang.blaze3d.platform.InputConstants.KEY_LALT);
        c.getInput().scroll(-1);
        c.waitTicks(5);
        c.getInput().releaseKey(com.mojang.blaze3d.platform.InputConstants.KEY_LALT);
        check(slot() == 2, "with Left Alt the wheel changes the hotbar slot");
        PhoneClient.phone.run(PhoneClient.phone::home);
        c.waitTicks(5);
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        c = context;
        c.getInput().resizeWindow(1280, 720);
        try (var world = c.worldBuilder().create()) {
            c.waitTicks(60);
            c.getInput().pressKey(PhoneClient.TOGGLE);
            c.waitTicks(20);
            check(open(), "the open key opens the phone");
            c.takeScreenshot("1-home");
            c.getInput().pressKey(PhoneClient.TOGGLE);
            c.waitTicks(5);
            check(!open() && PhoneClient.phone.mode() == Phone.Mode.HIDDEN, "the open key closes it again");

            c.getInput().pressKey(PhoneClient.NOTE);
            c.waitTicks(15);
            c.getInput().typeChars("Hello kk from Minecraft");
            c.getInput().pressKey(PhoneClient.TOGGLE);
            c.waitTicks(5);
            check(open(), "the open key does not close the phone while typing");
            check(PhoneClient.phone.store.data.notes.get(0).text.equals("Hello kk from Minecraft"), "quick note keeps the text");
            c.takeScreenshot("2-note");
            c.getInput().pressKey(Keys.ESCAPE);
            c.waitTicks(5);
            check(!open(), "Esc closes the phone");

            c.getInput().pressKey(PhoneClient.TOGGLE);
            c.waitTicks(10);
            click(Phone.SW / 2.0, Phone.SH - 8);
            check(PhoneClient.phone.currentApp().isEmpty(), "the home bar goes home");
            click(Phone.SW - 65, Phone.SH - 72);
            check(PhoneClient.phone.currentApp().equals("camera"), "clicking an icon opens the app");
            c.takeScreenshot("3-camera");
            click(Phone.SW / 2.0, 54 + 520 + 78);
            c.waitTicks(30);
            var photos = FabricLoader.getInstance().getConfigDir().resolve("pocketphone/photos");
            try (var s = Files.list(photos)) {
                check(s.count() == 1, "the shutter saves a photo");
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
            PhoneClient.phone.launch("photos");
            c.waitTicks(15);
            click(50, 160);
            c.waitTicks(10);
            c.takeScreenshot("4-photo");

            PhoneClient.phone.launch("railrush");
            c.waitTicks(10);
            c.getInput().pressKey(Keys.SPACE);
            c.waitTicks(25);
            c.takeScreenshot("5-game");
            c.getInput().pressKey(PhoneClient.HOLD);
            c.waitTicks(10);
            check(!open() && PhoneClient.phone.mode() == Phone.Mode.HELD, "J puts the phone in your hand");
            c.runOnClient(mc -> PhoneClient.phone.run(PhoneClient.phone::home));
            c.getInput().holdKeyFor(o -> o.keyUp, 15);
            c.takeScreenshot("6-held");
            c.getInput().pressKey(PhoneClient.TOGGLE);
            c.waitTicks(10);
            // Medium phone in a 1280x720 window: grab the top bar and drag it to the left.
            c.getInput().setCursorPos(640, 78);
            c.waitTick();
            c.getInput().holdMouse(0);
            c.waitTick();
            c.getInput().setCursorPos(400, 48);
            c.waitTick();
            c.getInput().setCursorPos(240, 48);
            c.waitTick();
            c.getInput().releaseMouse(0);
            c.waitTicks(3);
            var d = PhoneClient.phone.store.data;
            check(d.moved && Math.abs(d.posX * 1280 - 240) < 3 && Math.abs(d.posY * 720 - 330) < 3, "dragging the top bar moves the phone " + d.posX + " " + d.posY);
            c.takeScreenshot("7-dragged");
            c.getInput().pressKey(PhoneClient.HOLD);
            c.waitTicks(10);
            c.takeScreenshot("8-held-dragged");
            c.getInput().pressKey(PhoneClient.HOLD);
            c.waitTicks(5);
            check(PhoneClient.phone.mode() == Phone.Mode.HIDDEN, "J puts it away");
            shorts();
        }
        System.out.println("[phone test] all passed");
    }
}
