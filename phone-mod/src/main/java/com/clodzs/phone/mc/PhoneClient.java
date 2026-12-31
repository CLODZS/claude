package com.clodzs.phone.mc;

import com.clodzs.phone.apps.Shorts;
import com.clodzs.phone.core.Phone;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class PhoneClient implements ClientModInitializer {
    private static final KeyMapping.Category KEYS = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pocketphone", "keys"));
    private static final int NONE = InputConstants.UNKNOWN.getValue();

    // Minecraft remembers keys by name, so a new default only reaches existing players under a new name.
    public static final KeyMapping TOGGLE = key("open_phone", InputConstants.KEY_Z);
    public static final KeyMapping HOLD = key("hold", InputConstants.KEY_J);
    public static final KeyMapping NOTE = key("note", InputConstants.KEY_U);
    public static final KeyMapping NEXT = key("shorts_next", InputConstants.KEY_DOWN);
    public static final KeyMapping PREVIOUS = key("shorts_previous", InputConstants.KEY_UP);
    public static final KeyMapping PLAY = key("shorts_play", InputConstants.KEY_RIGHT);
    public static final KeyMapping SHORTS = key("shorts", NONE);
    public static final KeyMapping GAME = key("game", NONE);
    public static final KeyMapping CAMERA = key("camera", NONE);

    /** Keys that also work while the phone is open. */
    static final List<KeyMapping> CLOSERS = List.of(TOGGLE, HOLD);

    static final List<KeyMapping> ARROWS = List.of(NEXT, PREVIOUS, PLAY);
    static final List<KeyMapping> ALL = List.of(TOGGLE, HOLD, NOTE, NEXT, PREVIOUS, PLAY, SHORTS, GAME, CAMERA);

    public static Phone phone;
    private static boolean checkedKeys;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.pocketphone." + name, code, KEYS);
    }

    @Override
    public void onInitializeClient() {
        // The phone draws with Java2D off screen and must never touch the real desktop.
        System.setProperty("java.awt.headless", "true");
        for (KeyMapping k : ALL) KeyMappingHelper.registerKeyMapping(k);
        McHost host = new McHost();
        phone = new Phone(host, FabricLoader.getInstance().getConfigDir().resolve("pocketphone"));
        phone.start();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            host.tick();
            keys(mc);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> phone.stop());
        LevelRenderEvents.END_MAIN.register(ctx -> host.afterWorld());
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pocketphone", "held"), (g, delta) -> {
            if (phone.mode() == Phone.Mode.HELD) PhoneView.drawHeld(g, delta.getGameTimeDeltaPartialTick(false));
        });
    }

    private static void keys(Minecraft mc) {
        if (mc.level == null) {
            if (phone.mode() != Phone.Mode.HIDDEN) phone.setMode(Phone.Mode.HIDDEN);
            checkedKeys = false;
            return;
        }
        // On joining a world: by then every mod has loaded its keys.
        if (!checkedKeys && mc.player != null) {
            checkedKeys = true;
            fixKeys(mc, false);
        }
        while (TOGGLE.consumeClick()) open(mc);
        while (HOLD.consumeClick()) phone.setMode(phone.mode() == Phone.Mode.HELD ? Phone.Mode.HIDDEN : Phone.Mode.HELD);
        while (NOTE.consumeClick()) {
            phone.quickNote();
            open(mc);
        }
        while (SHORTS.consumeClick()) launch(mc, "shorts");
        while (GAME.consumeClick()) launch(mc, "railrush");
        while (CAMERA.consumeClick()) launch(mc, "camera");
        boolean watching = watching();
        while (NEXT.consumeClick()) if (watching) phone.run(() -> shorts().step(true));
        while (PREVIOUS.consumeClick()) if (watching) phone.run(() -> shorts().step(false));
        while (PLAY.consumeClick()) if (watching) phone.run(() -> shorts().toggle());
    }

    /** Tells the player only when something changed, or when they asked for the check. */
    static void fixKeys(Minecraft mc, boolean asked) {
        boolean moved = !KeyClashes.fix(mc, asked).isEmpty();
        if (mc.player == null || !moved && !asked) return;
        mc.player.sendSystemMessage(Component.literal((moved ? "Pocket Phone moved its keys so they don't clash with your other ones. " : "Pocket Phone keys don't clash with anything. ")
            + "Open: " + name(TOGGLE) + ", hold in hand: " + name(HOLD) + ", quick note: " + name(NOTE)));
    }

    static String name(KeyMapping k) {
        return k.isUnbound() ? "none" : k.getTranslatedKeyMessage().getString();
    }

    private static boolean watching() {
        return phone != null && phone.mode() == Phone.Mode.HELD && phone.currentApp().equals("shorts");
    }

    /** Mouse wheel while playing. Returns true when Shorts used it, so the hotbar should not. */
    public static boolean scrollHeld(double amount) {
        Minecraft mc = Minecraft.getInstance();
        if (amount == 0 || !watching() || mc.player == null || mc.gui.screen() != null || mc.gui.overlay() != null) return false;
        // Left Alt gives the wheel back to the hotbar.
        if (InputConstants.isKeyDown(mc.getWindow(), InputConstants.KEY_LALT)) return false;
        phone.run(() -> shorts().step(amount < 0));
        return true;
    }

    private static Shorts shorts() {
        return (Shorts) phone.app("shorts");
    }

    private static void launch(Minecraft mc, String app) {
        phone.launch(app);
        open(mc);
    }

    private static void open(Minecraft mc) {
        if (mc.gui.screen() == null) mc.gui.setScreen(new PhoneScreen());
    }

    /** A phone key was pressed while the phone is open. */
    static void fromScreen(KeyMapping k) {
        phone.setMode(k == HOLD ? Phone.Mode.HELD : Phone.Mode.HIDDEN);
        Minecraft.getInstance().gui.setScreen(null);
    }
}
