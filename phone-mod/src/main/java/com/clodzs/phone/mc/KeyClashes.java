package com.clodzs.phone.mc;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Moves the phone's own keys away from keys that the game or another mod already uses. Never changes anyone else's. */
final class KeyClashes {
    private static final String CHOSEN = "chosen by player";

    /** Tried in this order. The phone's own defaults and K are left out on purpose. */
    private static final int[] SPARE = {
        InputConstants.KEY_Y, InputConstants.KEY_H, InputConstants.KEY_N, InputConstants.KEY_B, InputConstants.KEY_V, InputConstants.KEY_G,
        InputConstants.KEY_R, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_GRAVE, InputConstants.KEY_LBRACKET,
        InputConstants.KEY_RBRACKET, InputConstants.KEY_SEMICOLON, InputConstants.KEY_APOSTROPHE, InputConstants.KEY_F6, InputConstants.KEY_F7,
        InputConstants.KEY_F8, InputConstants.KEY_F9, InputConstants.KEY_F10
    };

    /**
     * Returns the phone keys that had to move. A key the player picked in the controls menu is left alone, even if it clashes,
     * unless {@code all} is set.
     */
    static List<KeyMapping> fix(Minecraft mc, boolean all) {
        Map<String, String> before = PhoneClient.phone.store.data.keys, after = new TreeMap<>();
        Set<String> taken = others(mc);
        List<KeyMapping> check = new ArrayList<>(), moved = new ArrayList<>();
        for (KeyMapping k : PhoneClient.ALL) {
            String was = before.get(k.getName());
            if (all || was == null || was.equals(k.saveString())) check.add(k);
            else {
                after.put(k.getName(), CHOSEN);
                taken.add(k.saveString());
            }
        }
        for (KeyMapping k : check) {
            if (!k.isUnbound() && taken.contains(k.saveString())) {
                k.setKey(replacement(k, taken));
                moved.add(k);
            }
            if (!k.isUnbound()) taken.add(k.saveString());
            after.put(k.getName(), k.saveString());
        }
        if (!moved.isEmpty()) {
            KeyMapping.resetMapping();
            mc.options.save();
        }
        if (!after.equals(before)) {
            PhoneClient.phone.run(() -> {
                PhoneClient.phone.store.data.keys = after;
                PhoneClient.phone.store.touch();
            });
        }
        return moved;
    }

    private static InputConstants.Key replacement(KeyMapping k, Set<String> taken) {
        // The arrow keys are only a second way to do what the wheel does, so they are switched off rather than moved.
        if (PhoneClient.ARROWS.contains(k)) return InputConstants.UNKNOWN;
        for (int code : SPARE) {
            InputConstants.Key key = InputConstants.Type.KEYSYM.getOrCreate(code);
            if (!taken.contains(key.getName())) return key;
        }
        return InputConstants.UNKNOWN;
    }

    private static Set<String> others(Minecraft mc) {
        Set<String> used = new HashSet<>();
        for (KeyMapping k : mc.options.keyMappings) {
            // Debug keys only do something together with F3.
            if (!PhoneClient.ALL.contains(k) && !k.isUnbound() && k.getCategory() != KeyMapping.Category.DEBUG) used.add(k.saveString());
        }
        if (FabricLoader.getInstance().isModLoaded("malilib")) malilib(used);
        return used;
    }

    /**
     * Litematica, MiniHUD, Tweakeroo and the like keep their keys in the MaLiLib library, where the controls menu cannot see them.
     * Every key of a combination counts: with Litematica's M + S, neither M nor S is free.
     */
    private static void malilib(Set<String> used) {
        try {
            Object manager = Class.forName("fi.dy.masa.malilib.event.InputEventHandler").getMethod("getKeybindManager").invoke(null);
            for (Object category : (List<?>) call("IKeybindManager", manager, "getKeybindCategories")) {
                for (Object hotkey : (List<?>) call("KeybindCategory", category, "getHotkeys")) {
                    for (Object code : (List<?>) call("IKeybind", call("IHotkey", hotkey, "getKeybind"), "getKeys")) {
                        // Mouse buttons are stored as negative numbers.
                        if ((Integer) code > 0) used.add(InputConstants.Type.KEYSYM.getOrCreate((Integer) code).getName());
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            System.err.println("[PocketPhone] Could not read MaLiLib's keys, avoiding Litematica's usual ones: " + e);
            for (char c : "MIACSLPVRGTU".toCharArray()) used.add(InputConstants.Type.KEYSYM.getOrCreate(c).getName());
        }
    }

    private static Object call(String type, Object on, String method) throws ReflectiveOperationException {
        return Class.forName("fi.dy.masa.malilib.hotkeys." + type).getMethod(method).invoke(on);
    }
}
