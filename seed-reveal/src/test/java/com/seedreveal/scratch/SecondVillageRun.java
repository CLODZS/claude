package com.seedreveal.scratch;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.SharedConstants;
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
import org.junit.jupiter.api.Test;

/** One-off: which candidate seeds also have a taiga village near a second spot. */
class SecondVillageRun {
    static final int X = -1933, Z = 3478;

    @Test
    void run() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider lookup = VanillaRegistries.createLookup();
        var settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        var noises = lookup.lookupOrThrow(Registries.NOISE);
        MultiNoiseBiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(
                lookup.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        RandomSpreadStructurePlacement villages = new RandomSpreadStructurePlacement(34, 8, RandomSpreadType.LINEAR, 10387312);
        Path dir = Path.of("/home/user/claude/seed-reveal/download-page");
        List<String> out = new ArrayList<>();
        for (String file : new String[] {"taiga-village-seeds.txt", "snowy-village-seeds.txt"}) {
            for (String line : Files.readAllLines(dir.resolve(file))) {
                long seed = Long.parseLong(line.trim());
                ChunkPos c = villages.getPotentialStructureChunk(seed, Math.floorDiv(X >> 4, 34) * 34, Math.floorDiv(Z >> 4, 34) * 34);
                double d = Math.hypot(c.getMinBlockX() + 8 - X, c.getMinBlockZ() + 8 - Z);
                if (d > 120) continue;
                RandomState rs = RandomState.create(settings, noises, seed);
                boolean taiga = window(biomes, rs, c, Set.of(Biomes.TAIGA));
                boolean beach = near(biomes, rs, c, Set.of(Biomes.BEACH, Biomes.SNOWY_BEACH, Biomes.STONY_SHORE));
                out.add(String.format("%s first=%s d=%.0f centre x %d z %d taiga=%s beachNearby=%s",
                        seed, file.startsWith("taiga") ? "taiga" : "snowy", d, c.getMinBlockX() + 8, c.getMinBlockZ() + 8, taiga, beach));
            }
        }
        Files.write(Path.of("/tmp/claude-0/s/997224727510/scratchpad/second-village.txt"), out);
        System.out.println("SECOND " + out.size());
    }

    static boolean is(MultiNoiseBiomeSource b, RandomState rs, int x, int z, int[] ys, Set<ResourceKey<Biome>> ok) {
        for (int y : ys) {
            if (b.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), rs.sampler()).unwrapKey().map(ok::contains).orElse(false)) return true;
        }
        return false;
    }

    static boolean window(MultiNoiseBiomeSource b, RandomState rs, ChunkPos c, Set<ResourceKey<Biome>> ok) {
        for (int dx = -20; dx <= 20; dx += 4)
            for (int dz = -20; dz <= 20; dz += 4)
                if (is(b, rs, c.getMinBlockX() + dx, c.getMinBlockZ() + dz, new int[] {64, 80, 96, 112}, ok)) return true;
        return false;
    }

    /** Beach anywhere within about 100 blocks of the village centre. */
    static boolean near(MultiNoiseBiomeSource b, RandomState rs, ChunkPos c, Set<ResourceKey<Biome>> ok) {
        for (int dx = -100; dx <= 100; dx += 8)
            for (int dz = -100; dz <= 100; dz += 8)
                if (is(b, rs, c.getMinBlockX() + 8 + dx, c.getMinBlockZ() + 8 + dz, new int[] {63, 70}, ok)) return true;
        return false;
    }
}
