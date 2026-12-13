package com.seedreveal;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends each player the world seed in chat when they join.
 *
 * Runs on the server side, so it works in singleplayer (the built-in server)
 * and on any dedicated or LAN server that has the mod installed.
 */
public class SeedReveal implements ModInitializer {
    public static final String MOD_ID = "seedreveal";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                tellSeed(handler.getPlayer(), server));
        LOGGER.info("Seed Reveal loaded: players will be told the world seed on join");
    }

    private static void tellSeed(ServerPlayer player, MinecraftServer server) {
        long seed = server.overworld().getSeed();
        String seedText = Long.toString(seed);

        MutableComponent seedButton = Component.literal("[" + seedText + "]")
                .withStyle(style -> style
                        .withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent.CopyToClipboard(seedText))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy the seed"))));

        player.sendSystemMessage(Component.literal("This world's seed is ")
                .withStyle(ChatFormatting.GRAY)
                .append(seedButton));
    }
}
