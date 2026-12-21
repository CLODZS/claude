package com.seedreveal.detect;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Works out which chunk a shipwreck started in from one of its chests.
 *
 * <p>In Minecraft 26.2 (ShipwreckStructure / ShipwreckPieces) a shipwreck is one of 20
 * templates, placed with its corner at the north-west corner of the start chunk and
 * rotated a random quarter turn around the fixed pivot (4, 0, 15). Its height also
 * varies. So for a chest at a known position, each (template, chest, rotation) guess
 * gives one possible template corner. A guess only counts if that corner sits exactly on
 * a chunk corner and the rest of the template's blocks are really there.
 *
 * <p>The templates are read from the game jar, where the built-in server keeps them.
 */
public final class ShipwreckMatcher {
    private static final BlockPos PIVOT = new BlockPos(4, 0, 15);
    private static final String[] TEMPLATE_NAMES = {
            "with_mast", "with_mast_degraded",
            "upsidedown_full", "upsidedown_fronthalf", "upsidedown_backhalf",
            "upsidedown_full_degraded", "upsidedown_fronthalf_degraded", "upsidedown_backhalf_degraded",
            "sideways_full", "sideways_fronthalf", "sideways_backhalf",
            "sideways_full_degraded", "sideways_fronthalf_degraded", "sideways_backhalf_degraded",
            "rightsideup_full", "rightsideup_fronthalf", "rightsideup_backhalf",
            "rightsideup_full_degraded", "rightsideup_fronthalf_degraded", "rightsideup_backhalf_degraded"};

    /** Blocks checked per guess; spread evenly over the template. */
    private static final int MAX_SAMPLES = 160;
    /** A guess needs this many loaded blocks checked before it can be accepted or rejected. */
    static final int MIN_CHECKED = 40;
    private static final double MIN_MATCH_RATIO = 0.85;

    /**
     * A template's blocks, in template coordinates (before rotation). Each template has 8
     * palettes (one per wood type) and the game picks one at random, so every position
     * lists the blocks any palette puts there.
     */
    record Template(String name, List<BlockPos> chests, List<BlockPos> positions, List<Set<Block>> blocks) {
    }

    /** What the matcher can see of the world. */
    public interface World {
        boolean isLoaded(int chunkX, int chunkZ);

        Block getBlock(BlockPos pos);
    }

    public enum Outcome { FOUND, NOT_A_SHIPWRECK, NEED_MORE_CHUNKS }

    public record Match(Outcome outcome, int chunkX, int chunkZ) {
        static final Match NONE = new Match(Outcome.NOT_A_SHIPWRECK, 0, 0);
        static final Match WAIT = new Match(Outcome.NEED_MORE_CHUNKS, 0, 0);
    }

    private static List<Template> templates;

    private ShipwreckMatcher() {
    }

    /** Loads the templates on first use. Returns an empty list if they can't be read. */
    public static synchronized List<Template> templates() {
        if (templates == null) {
            List<Template> list = new ArrayList<>();
            for (String name : TEMPLATE_NAMES) {
                Template t = load(name);
                if (t != null) {
                    list.add(t);
                }
            }
            templates = List.copyOf(list);
        }
        return templates;
    }

    private static Template load(String name) {
        String path = "/data/minecraft/structure/shipwreck/" + name + ".nbt";
        try (InputStream in = ShipwreckMatcher.class.getResourceAsStream(path)) {
            if (in == null) {
                return null;
            }
            CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            List<ListTag> paletteTags = new ArrayList<>();
            tag.getList("palettes").ifPresentOrElse(
                    all -> {
                        for (int i = 0; i < all.size(); i++) {
                            paletteTags.add(all.getListOrEmpty(i));
                        }
                    },
                    () -> paletteTags.add(tag.getListOrEmpty("palette")));
            List<List<Block>> palettes = new ArrayList<>();
            for (ListTag paletteTag : paletteTags) {
                List<Block> palette = new ArrayList<>();
                for (int i = 0; i < paletteTag.size(); i++) {
                    palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, paletteTag.getCompoundOrEmpty(i)).getBlock());
                }
                palettes.add(palette);
            }
            List<BlockPos> chests = new ArrayList<>();
            List<BlockPos> positions = new ArrayList<>();
            List<Set<Block>> blocks = new ArrayList<>();
            tag.getListOrEmpty("blocks").compoundStream().forEach(b -> {
                ListTag p = b.getListOrEmpty("pos");
                BlockPos pos = new BlockPos(p.getIntOr(0, 0), p.getIntOr(1, 0), p.getIntOr(2, 0));
                int state = b.getIntOr("state", 0);
                Set<Block> options = new HashSet<>();
                for (List<Block> palette : palettes) {
                    options.add(palette.get(state));
                }
                // Air and structure blocks are never placed (BlockIgnoreProcessor.STRUCTURE_AND_AIR).
                options.removeAll(List.of(Blocks.AIR, Blocks.STRUCTURE_BLOCK, Blocks.STRUCTURE_VOID));
                if (options.isEmpty()) {
                    return;
                }
                if (options.equals(Set.of(Blocks.CHEST))) {
                    chests.add(pos);
                }
                positions.add(pos);
                blocks.add(Set.copyOf(options));
            });
            return new Template(name, List.copyOf(chests), List.copyOf(positions), List.copyOf(blocks));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Tries every way the chest at {@code chestPos} could belong to a shipwreck. */
    public static Match match(World world, BlockPos chestPos) {
        boolean waiting = false;
        for (Template t : templates()) {
            for (BlockPos chest : t.chests()) {
                for (Rotation rotation : Rotation.values()) {
                    BlockPos rotated = StructureTemplate.transform(chest, Mirror.NONE, rotation, PIVOT);
                    BlockPos origin = chestPos.subtract(rotated);
                    if ((origin.getX() & 15) != 0 || (origin.getZ() & 15) != 0) {
                        continue;
                    }
                    switch (check(world, t, rotation, origin)) {
                        case FOUND -> {
                            return new Match(Outcome.FOUND, origin.getX() >> 4, origin.getZ() >> 4);
                        }
                        case NEED_MORE_CHUNKS -> waiting = true;
                        case NOT_A_SHIPWRECK -> {
                        }
                    }
                }
            }
        }
        return waiting ? Match.WAIT : Match.NONE;
    }

    private static Outcome check(World world, Template t, Rotation rotation, BlockPos origin) {
        int total = t.positions().size();
        int step = Math.max(1, total / MAX_SAMPLES);
        int checked = 0;
        int matched = 0;
        for (int i = 0; i < total; i += step) {
            BlockPos pos = origin.offset(StructureTemplate.transform(t.positions().get(i), Mirror.NONE, rotation, PIVOT));
            if (!world.isLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
                continue;
            }
            checked++;
            if (t.blocks().get(i).contains(world.getBlock(pos))) {
                matched++;
            }
        }
        // Too few blocks seen to say yes, but already clearly wrong? Then it's a no.
        int unseen = (total + step - 1) / step - checked;
        if (checked - matched > (1 - MIN_MATCH_RATIO) * (checked + unseen)) {
            return Outcome.NOT_A_SHIPWRECK;
        }
        if (checked < MIN_CHECKED) {
            return Outcome.NEED_MORE_CHUNKS;
        }
        return matched >= MIN_MATCH_RATIO * checked ? Outcome.FOUND : Outcome.NOT_A_SHIPWRECK;
    }

    /** Names of every template that has a chest, for tests. */
    static Set<String> templatesWithChests() {
        Set<String> names = new LinkedHashSet<>();
        for (Template t : templates()) {
            if (!t.chests().isEmpty()) {
                names.add(t.name());
            }
        }
        return names;
    }
}
