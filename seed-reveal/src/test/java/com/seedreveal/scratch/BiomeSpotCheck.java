package com.seedreveal.scratch;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.junit.jupiter.api.Test;

class BiomeSpotCheck {
    @Test
    void run() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider lookup = VanillaRegistries.createLookup();
        RandomState rs = RandomState.create(lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value(),
                lookup.lookupOrThrow(Registries.NOISE), 76073393304349L);
        MultiNoiseBiomeSource b = MultiNoiseBiomeSource.createFromPreset(
                lookup.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        int[][] pts = {{-1900, 3100}, {-1500, 2950}, {-1300, 2900}, {-2650, 2900}, {-2300, 2950}, {-1450, 3450}, {-2750, 3250}, {-1100, 2850}};
        for (int[] p : pts) {
            System.out.println("SPOT " + p[0] + "," + p[1] + " -> " + b.getNoiseBiome(QuartPos.fromBlock(p[0]), QuartPos.fromBlock(64), QuartPos.fromBlock(p[1]), rs.sampler()).unwrapKey().orElseThrow().identifier());
        }
    }
}
