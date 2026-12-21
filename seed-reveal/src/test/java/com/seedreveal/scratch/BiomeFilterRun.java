package com.seedreveal.scratch;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.junit.jupiter.api.Test;

/** One-off: filter full 64-bit seeds by the biomes Minecraft 26.2 itself generates. Not part of the mod. */
class BiomeFilterRun {
    static final long[] SEEDS48 = {44393714529053L, 76073393304349L, 105382183023389L, 15222195991325L,
            36602610299677L, 105227597755165L, 65911400018717L, 73702504248093L};
    static final int[][] SHIPS = {{960, 5600}, {848, 5904}, {1216, 5920}, {1200, 5616}, {2384, 6256}, {2832, 6368},
            {2688, 5808}, {2560, 5792}, {2480, 5648}, {2576, 4816}};
    static final Set<ResourceKey<Biome>> SHIP_OK = Set.of(Biomes.DEEP_FROZEN_OCEAN, Biomes.DEEP_COLD_OCEAN, Biomes.DEEP_OCEAN,
            Biomes.DEEP_LUKEWARM_OCEAN, Biomes.FROZEN_OCEAN, Biomes.OCEAN, Biomes.COLD_OCEAN, Biomes.LUKEWARM_OCEAN,
            Biomes.WARM_OCEAN, Biomes.BEACH, Biomes.SNOWY_BEACH);

    @Test
    void run() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider lookup = VanillaRegistries.createLookup();
        NoiseGeneratorSettings settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        HolderGetter<NormalNoise.NoiseParameters> noises = lookup.lookupOrThrow(Registries.NOISE);
        MultiNoiseBiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(
                lookup.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        RandomSpreadStructurePlacement villages = new RandomSpreadStructurePlacement(34, 8, RandomSpreadType.LINEAR, 10387312);

        int limit = Integer.getInteger("limit", 1 << 16);
        Path out = Path.of(System.getProperty("out", "/tmp/claude-0/s/997224727510/scratchpad/biome-results.txt"));
        List<String> results = Collections.synchronizedList(new ArrayList<>());
        AtomicLong done = new AtomicLong();
        long start = System.nanoTime();

        for (long s48 : SEEDS48) {
            // The village chunk this seed puts near -1900, 3100.
            ChunkPos best = null;
            double bestD = 1e9;
            for (int rx = -4; rx <= -2; rx++) {
                for (int rz = 4; rz <= 7; rz++) {
                    ChunkPos c = villages.getPotentialStructureChunk(s48, rx * 34, rz * 34);
                    double d = Math.hypot(c.getMinBlockX() + 8 + 1900, c.getMinBlockZ() + 8 - 3100);
                    if (d < bestD) { bestD = d; best = c; }
                }
            }
            final ChunkPos village = best;
            IntStream.range(0, limit).parallel().forEach(top -> {
                long seed = ((long) top << 48) | s48;
                RandomState rs = RandomState.create(settings, noises, seed);
                for (int[] ship : SHIPS) {
                    int qx = QuartPos.fromBlock(ship[0] + 8), qz = QuartPos.fromBlock(ship[1] + 8);
                    if (!is(biomes, rs, qx, qz, new int[] {30, 45, 62}, SHIP_OK)) {
                        done.incrementAndGet();
                        return;
                    }
                }
                String kind = null;
                if (window(biomes, rs, village, Set.of(Biomes.TAIGA))) kind = "taiga";
                else if (window(biomes, rs, village, Set.of(Biomes.SNOWY_PLAINS))) kind = "snowy";
                if (kind != null) {
                    results.add(kind + " " + seed + " village chunk " + village.x() + "," + village.z()
                            + " (centre ~x " + (village.getMinBlockX() + 8) + " z " + (village.getMinBlockZ() + 8) + ")");
                }
                done.incrementAndGet();
            });
            System.out.printf("seed48 %d done, %d total, %.1fs, %d hits so far%n", s48, done.get(), (System.nanoTime() - start) / 1e9, results.size());
        }
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out))) {
            results.stream().sorted().forEach(w::println);
        }
        System.out.printf("DONE %d seeds in %.1fs, %d hits%n", done.get(), (System.nanoTime() - start) / 1e9, results.size());
    }

    private static boolean is(MultiNoiseBiomeSource b, RandomState rs, int qx, int qz, int[] ys, Set<ResourceKey<Biome>> ok) {
        for (int y : ys) {
            Holder<Biome> h = b.getNoiseBiome(qx, QuartPos.fromBlock(y), qz, rs.sampler());
            if (h.unwrapKey().map(ok::contains).orElse(false)) return true;
        }
        return false;
    }

    /** The start piece's centre lies within about 20 blocks of the chunk corner, depending on piece and rotation. */
    private static boolean window(MultiNoiseBiomeSource b, RandomState rs, ChunkPos c, Set<ResourceKey<Biome>> ok) {
        for (int dx = -20; dx <= 20; dx += 4) {
            for (int dz = -20; dz <= 20; dz += 4) {
                if (is(b, rs, QuartPos.fromBlock(c.getMinBlockX() + dx), QuartPos.fromBlock(c.getMinBlockZ() + dz), new int[] {64, 80, 96, 112}, ok)) {
                    return true;
                }
            }
        }
        return false;
    }
}
