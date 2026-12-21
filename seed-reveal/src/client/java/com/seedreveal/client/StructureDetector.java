package com.seedreveal.client;

import com.seedreveal.crack.Observation;
import com.seedreveal.crack.StructureType;
import com.seedreveal.detect.ShipwreckMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Recognises structures in a freshly loaded chunk and works out which chunk each one
 * started in. Every structure used here is built from the north-west corner of its
 * start chunk (see SinglePieceStructure, SwampHutStructure and ShipwreckStructure in
 * Minecraft 26.2).
 */
final class StructureDetector {
    private static final Block BLUE = Blocks.DYED_TERRACOTTA.blue();
    private static final Block ORANGE = Blocks.DYED_TERRACOTTA.orange();

    /** Orange terracotta around the blue centre, in both of a desert pyramid's floor patterns. */
    private static final int[][] PYRAMID_PATTERN = {
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1},
            {2, 0}, {-2, 0}, {0, 2}, {0, -2},
            {3, 0}, {-3, 0}, {0, 3}, {0, -3}};
    private static final int PATTERN_MATCHES_NEEDED = 6;

    private static final Predicate<BlockState> JUNGLE_OR_HUT_MARKER = state ->
            state.is(Blocks.STICKY_PISTON) || state.is(Blocks.TRIPWIRE_HOOK)
                    || state.is(Blocks.POTTED_RED_MUSHROOM) || state.is(Blocks.CAULDRON);

    private StructureDetector() {
    }

    /**
     * Looks for structures in a chunk. Chests that might belong to a shipwreck whose other
     * chunks haven't loaded yet are added to {@code undecidedChests} so they can be tried
     * again later with {@link #checkShipwreckChest}.
     */
    static List<Observation> detect(ClientLevel level, LevelChunk chunk, List<BlockPos> undecidedChests) {
        List<Observation> found = new ArrayList<>();
        ChunkPos pos = chunk.getPos();
        LevelChunkSection[] sections = chunk.getSections();
        int minSectionY = chunk.getMinSectionY();

        boolean maybeJungleOrHut = false;
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir()) {
                continue;
            }
            if (section.maybeHas(state -> state.is(BLUE))) {
                findPyramids(level, pos, section, (minSectionY + i) << 4, found);
            }
            if (section.maybeHas(JUNGLE_OR_HUT_MARKER)) {
                maybeJungleOrHut = true;
            }
            if (section.maybeHas(state -> state.is(Blocks.CHEST))) {
                findShipwrecks(level, pos, section, (minSectionY + i) << 4, found, undecidedChests);
            }
        }

        if (maybeJungleOrHut) {
            findJungleTempleOrSwampHut(pos, sections, found);
        }
        return found;
    }

    /**
     * The main floor's blue terracotta is at (10, 10) inside the start chunk. The basement
     * room's is at (16, 7), (16, 13), (13, 16) or (7, 16) from the chunk corner, depending
     * on which way the pyramid faces, so its block coordinates are never 10 and 10 mod 16.
     */
    private static void findPyramids(ClientLevel level, ChunkPos pos, LevelChunkSection section, int baseY, List<Observation> found) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                Observation candidate = pyramidStartFor(pos, x, z);
                if (candidate == null) {
                    continue;
                }
                for (int y = 0; y < 16; y++) {
                    if (section.getBlockState(x, y, z).is(BLUE)
                            && hasPyramidPattern(level, new BlockPos(pos.getMinBlockX() + x, baseY + y, pos.getMinBlockZ() + z))) {
                        found.add(candidate);
                        return;
                    }
                }
            }
        }
    }

    private static Observation pyramidStartFor(ChunkPos pos, int x, int z) {
        StructureType type = StructureType.DESERT_PYRAMID;
        if (x == 10 && z == 10) {
            return new Observation(type, pos.x(), pos.z());
        }
        if (x == 0 && (z == 7 || z == 13)) {
            return new Observation(type, pos.x() - 1, pos.z());
        }
        if (z == 0 && (x == 7 || x == 13)) {
            return new Observation(type, pos.x(), pos.z() - 1);
        }
        return null;
    }

    private static boolean hasPyramidPattern(ClientLevel level, BlockPos center) {
        int matches = 0;
        for (int[] offset : PYRAMID_PATTERN) {
            BlockPos p = center.offset(offset[0], 0, offset[1]);
            if (level.hasChunk(p.getX() >> 4, p.getZ() >> 4) && level.getBlockState(p).is(ORANGE)) {
                matches++;
            }
        }
        return matches >= PATTERN_MATCHES_NEEDED;
    }

    private static void findShipwrecks(ClientLevel level, ChunkPos pos, LevelChunkSection section, int baseY,
                                       List<Observation> found, List<BlockPos> undecidedChests) {
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (section.getBlockState(x, y, z).is(Blocks.CHEST)) {
                        BlockPos chest = new BlockPos(pos.getMinBlockX() + x, baseY + y, pos.getMinBlockZ() + z);
                        ShipwreckMatcher.Match m = checkShipwreckChest(level, chest);
                        if (m.outcome() == ShipwreckMatcher.Outcome.FOUND) {
                            found.add(new Observation(StructureType.SHIPWRECK, m.chunkX(), m.chunkZ()));
                        } else if (m.outcome() == ShipwreckMatcher.Outcome.NEED_MORE_CHUNKS) {
                            undecidedChests.add(chest);
                        }
                    }
                }
            }
        }
    }

    static ShipwreckMatcher.Match checkShipwreckChest(ClientLevel level, BlockPos chest) {
        return ShipwreckMatcher.match(new ShipwreckMatcher.World() {
            @Override
            public boolean isLoaded(int chunkX, int chunkZ) {
                return level.hasChunk(chunkX, chunkZ);
            }

            @Override
            public Block getBlock(BlockPos p) {
                return level.getBlockState(p).getBlock();
            }
        }, chest);
    }

    /** Jungle temples (12x15) and swamp huts (7x9) fit entirely inside their start chunk. */
    private static void findJungleTempleOrSwampHut(ChunkPos pos, LevelChunkSection[] sections, List<Observation> found) {
        int stickyPistons = 0;
        int tripwireHooks = 0;
        int chiseledStoneBricks = 0;
        int pottedRedMushrooms = 0;
        int craftingTables = 0;
        int cauldrons = 0;
        int sprucePlanks = 0;

        for (LevelChunkSection section : sections) {
            if (section.hasOnlyAir()) {
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState s = section.getBlockState(x, y, z);
                        if (s.isAir()) {
                            continue;
                        }
                        if (s.is(Blocks.STICKY_PISTON)) stickyPistons++;
                        else if (s.is(Blocks.TRIPWIRE_HOOK)) tripwireHooks++;
                        else if (s.is(Blocks.CHISELED_STONE_BRICKS)) chiseledStoneBricks++;
                        else if (s.is(Blocks.POTTED_RED_MUSHROOM)) pottedRedMushrooms++;
                        else if (s.is(Blocks.CRAFTING_TABLE)) craftingTables++;
                        else if (s.is(Blocks.CAULDRON)) cauldrons++;
                        else if (s.is(Blocks.SPRUCE_PLANKS)) sprucePlanks++;
                    }
                }
            }
        }

        if (stickyPistons >= 3 && tripwireHooks >= 2 && chiseledStoneBricks >= 1) {
            found.add(new Observation(StructureType.JUNGLE_TEMPLE, pos.x(), pos.z()));
        }
        if (pottedRedMushrooms >= 1 && craftingTables >= 1 && cauldrons >= 1 && sprucePlanks >= 10) {
            found.add(new Observation(StructureType.SWAMP_HUT, pos.x(), pos.z()));
        }
    }
}
