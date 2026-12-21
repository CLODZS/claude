package com.seedreveal.client;

import com.seedreveal.SeedReveal;
import com.seedreveal.client.mixin.BiomeManagerAccessor;
import com.seedreveal.crack.Observation;
import com.seedreveal.crack.SeedCracker;
import com.seedreveal.crack.StructureType;
import com.seedreveal.detect.ShipwreckMatcher;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ForkJoinPool;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * On servers that don't run Seed Reveal, works the seed out from structures the player
 * passes, then checks it against the hashed seed every server sends.
 */
public class SeedRevealClient implements ClientModInitializer {
    /** Structures needed before cracking starts on its own. */
    private static final int AUTO_CRACK_AT = 6;
    /** Fewest structures {@code /seedcrack now} accepts. */
    private static final int MIN_STRUCTURES = 5;

    /** Leaves one core free so the game keeps running smoothly while cracking. */
    private static final ForkJoinPool CRACK_POOL =
            new ForkJoinPool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1));

    private final Set<Observation> observations = new LinkedHashSet<>();
    /** Chests that may be in a shipwreck that hasn't fully loaded yet. */
    private final Set<BlockPos> undecidedChests = new LinkedHashSet<>();
    private static final int MAX_UNDECIDED_CHESTS = 256;
    private boolean active;
    private Long hashedSeed;
    private boolean cracking;
    private int nextAutoCrack = AUTO_CRACK_AT;
    private Long result;
    /** Bumped on every join or reset so a crack from an old world is ignored. */
    private int session;

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> onJoin(client));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            session++;
            active = false;
        });
        ClientChunkEvents.CHUNK_LOAD.register(this::onChunkLoad);
        registerCommands();
        int templates = ShipwreckMatcher.templates().size();
        if (templates == 0) {
            SeedReveal.LOGGER.warn("Couldn't read the shipwreck templates from the game; shipwrecks won't be detected");
        } else {
            SeedReveal.LOGGER.info("Loaded {} shipwreck templates for seed cracking", templates);
        }
    }

    private void onJoin(Minecraft client) {
        reset();
        // In singleplayer and on your own LAN world the built-in server knows the seed,
        // and the server half of this mod already tells you.
        active = !client.hasSingleplayerServer();
        if (active) {
            say(client, Component.literal("This server doesn't share its seed. Explore and I'll work it out from desert pyramids, jungle temples, swamp huts and shipwrecks ("
                    + AUTO_CRACK_AT + " needed). Type /seedcrack for progress.").withStyle(ChatFormatting.GRAY));
        }
    }

    private void reset() {
        session++;
        observations.clear();
        undecidedChests.clear();
        hashedSeed = null;
        cracking = false;
        nextAutoCrack = AUTO_CRACK_AT;
        result = null;
    }

    private void onChunkLoad(ClientLevel level, LevelChunk chunk) {
        if (!active || result != null || level.dimension() != Level.OVERWORLD) {
            return;
        }
        hashedSeed = ((BiomeManagerAccessor) level.getBiomeManager()).seedreveal$getBiomeZoomSeed();

        List<Observation> found = new ArrayList<>(recheckUndecidedChests(level, chunk.getPos().x(), chunk.getPos().z()));
        List<BlockPos> undecided = new ArrayList<>();
        found.addAll(StructureDetector.detect(level, chunk, undecided));
        for (BlockPos chest : undecided) {
            if (undecidedChests.size() >= MAX_UNDECIDED_CHESTS) {
                undecidedChests.remove(undecidedChests.iterator().next());
            }
            undecidedChests.add(chest);
        }

        for (Observation o : found) {
            if (o.isPossible() && observations.add(o)) {
                Minecraft client = Minecraft.getInstance();
                say(client, Component.literal("Found a " + o.type().displayName + " (" + observations.size() + "/" + nextAutoCrack + ")")
                        .withStyle(ChatFormatting.GRAY));
                if (!cracking && observations.size() >= nextAutoCrack) {
                    startCrack(client);
                }
            }
        }
    }

    /** A newly loaded chunk may complete a shipwreck that an earlier chest belonged to. */
    private List<Observation> recheckUndecidedChests(ClientLevel level, int chunkX, int chunkZ) {
        List<Observation> found = new ArrayList<>();
        Iterator<BlockPos> it = undecidedChests.iterator();
        while (it.hasNext()) {
            BlockPos chest = it.next();
            // Shipwrecks are at most 28 blocks long, so only chunks this close can matter.
            if (Math.abs((chest.getX() >> 4) - chunkX) > 2 || Math.abs((chest.getZ() >> 4) - chunkZ) > 2) {
                continue;
            }
            ShipwreckMatcher.Match m = StructureDetector.checkShipwreckChest(level, chest);
            if (m.outcome() != ShipwreckMatcher.Outcome.NEED_MORE_CHUNKS) {
                it.remove();
            }
            if (m.outcome() == ShipwreckMatcher.Outcome.FOUND) {
                found.add(new Observation(StructureType.SHIPWRECK, m.chunkX(), m.chunkZ()));
            }
        }
        return found;
    }

    private void startCrack(Minecraft client) {
        cracking = true;
        int crackSession = session;
        List<Observation> snapshot = new ArrayList<>(observations);
        Long hash = hashedSeed;
        say(client, Component.literal("Working out the seed from " + snapshot.size() + " structures. This can take a minute or two.")
                .withStyle(ChatFormatting.YELLOW));
        CRACK_POOL.submit(() -> {
            SeedCracker.Result r;
            try {
                r = SeedCracker.crack(snapshot, hash);
            } catch (RuntimeException e) {
                SeedReveal.LOGGER.error("Seed cracking failed", e);
                r = null;
            }
            SeedCracker.Result finalResult = r;
            client.execute(() -> {
                if (crackSession == session) {
                    cracking = false;
                    onCrackDone(client, snapshot.size(), finalResult);
                }
            });
        });
    }

    private void onCrackDone(Minecraft client, int used, SeedCracker.Result r) {
        if (r == null) {
            say(client, Component.literal("Something went wrong while cracking; see the game log.").withStyle(ChatFormatting.RED));
            return;
        }
        if (r.worldSeeds().size() == 1) {
            result = r.worldSeeds().get(0);
            say(client, Component.literal("This world's seed is ").withStyle(ChatFormatting.GRAY)
                    .append(SeedReveal.seedButton(result)));
            return;
        }
        if (r.worldSeeds().size() > 1) {
            MutableComponent msg = Component.literal("A few seeds fit; one of these is it: ").withStyle(ChatFormatting.GRAY);
            for (long seed : r.worldSeeds()) {
                msg.append(SeedReveal.seedButton(seed)).append(" ");
            }
            say(client, msg);
            return;
        }
        if (r.structureSeeds().isEmpty()) {
            say(client, Component.literal("No seed fits the structures found. One was probably misread, or this server changes how structures are placed. Type /seedcrack reset to start over.")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        if (r.tooManyCandidates()) {
            nextAutoCrack = used + 1;
            say(client, Component.literal("Not enough to go on yet. I'll try again after the next structure.").withStyle(ChatFormatting.YELLOW));
            return;
        }
        // Structures matched but no full seed matched the server's hash: the server is
        // probably sending a fake hash. Structure positions only use the lower 48 bits.
        if (r.structureSeeds().size() == 1) {
            long structureSeed = r.structureSeeds().get(0);
            say(client, Component.literal("The server seems to hide its real seed hash, so only the lower 48 bits are known: ")
                    .withStyle(ChatFormatting.YELLOW)
                    .append(SeedReveal.seedButton(structureSeed))
                    .append(Component.literal(". Structures will match this seed but biomes won't.").withStyle(ChatFormatting.YELLOW)));
        } else {
            nextAutoCrack = used + 1;
            say(client, Component.literal("The server seems to hide its real seed hash. " + r.structureSeeds().size()
                    + " partial seeds still fit; I'll try again after the next structure.").withStyle(ChatFormatting.YELLOW));
        }
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
                ClientCommands.literal("seedcrack")
                        .executes(ctx -> {
                            ctx.getSource().sendFeedback(prefix().append(status()));
                            return 1;
                        })
                        .then(ClientCommands.literal("reset").executes(ctx -> {
                            reset();
                            active = !ctx.getSource().getClient().hasSingleplayerServer();
                            ctx.getSource().sendFeedback(prefix().append("Forgot every structure found so far."));
                            return 1;
                        }))
                        .then(ClientCommands.literal("now").executes(ctx -> {
                            if (cracking) {
                                ctx.getSource().sendError(prefix().append("Already working on it."));
                            } else if (observations.size() < MIN_STRUCTURES) {
                                ctx.getSource().sendError(prefix().append("Need at least " + MIN_STRUCTURES + " structures; found " + observations.size() + "."));
                            } else {
                                startCrack(ctx.getSource().getClient());
                            }
                            return 1;
                        }))));
    }

    private String status() {
        if (!active) {
            return "Not needed here: in singleplayer the seed is shown when you join.";
        }
        if (result != null) {
            return "The seed is " + result + ".";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(cracking ? "Cracking now. " : "")
                .append("Found ").append(observations.size()).append(" of ").append(nextAutoCrack).append(" structures");
        for (Observation o : observations) {
            sb.append("\n - ").append(o.type().displayName).append(" at x ").append(o.chunkX() * 16).append(", z ").append(o.chunkZ() * 16);
        }
        sb.append(hashedSeed == null ? "\nNo seed hash received yet (go to the overworld)." : "");
        return sb.toString();
    }

    private static MutableComponent prefix() {
        return Component.literal("[Seed Reveal] ").withStyle(ChatFormatting.GOLD);
    }

    private static void say(Minecraft client, Component message) {
        if (client.player != null) {
            client.player.sendSystemMessage(prefix().append(message));
        }
    }
}
