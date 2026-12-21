package com.seedreveal.crack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Checks the cracker against Minecraft's own placement and seed-hash code. */
class SeedCrackerTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Where the game would put this structure type in the given region. */
    private static Observation place(long seed, StructureType type, int regionX, int regionZ) {
        RandomSpreadStructurePlacement placement =
                new RandomSpreadStructurePlacement(type.spacing, type.separation, RandomSpreadType.LINEAR, type.salt);
        ChunkPos pos = placement.getPotentialStructureChunk(seed, regionX * type.spacing, regionZ * type.spacing);
        return new Observation(type, pos.x(), pos.z());
    }

    private static List<Observation> randomObservations(long seed, int count, Random random) {
        StructureType[] types = StructureType.values();
        List<Observation> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            StructureType type = types[random.nextInt(types.length)];
            list.add(place(seed, type, random.nextInt(40) - 20, random.nextInt(40) - 20));
        }
        return list;
    }

    @Test
    void hashMatchesMinecraft() {
        Random random = new Random(1);
        for (int i = 0; i < 1000; i++) {
            long seed = random.nextLong();
            assertEquals(BiomeManager.obfuscateSeed(seed), SeedCracker.hashSeed(seed));
        }
    }

    @Test
    void nextIntMatchesJavaRandom() {
        Random random = new Random(2);
        for (int i = 0; i < 10000; i++) {
            long seed = random.nextLong();
            int bound = 1 + random.nextInt(100);
            long[] state = {(seed ^ 0x5DEECE66DL) & ((1L << 48) - 1)};
            assertEquals(new Random(seed).nextInt(bound), SeedCracker.nextInt(state, bound));
        }
    }

    @Test
    void cracksFullSeedFromSixStructures() {
        Random random = new Random(3);
        for (long seed : new long[] {-4172144997902289642L, "hello".hashCode()}) {
            List<Observation> obs = randomObservations(seed, 6, random);
            long start = System.nanoTime();
            SeedCracker.Result result = SeedCracker.crack(obs, BiomeManager.obfuscateSeed(seed));
            System.out.printf("6 structures: %d candidates, %.1f s%n", result.structureSeeds().size(), (System.nanoTime() - start) / 1e9);
            assertTrue(result.structureSeeds().contains(seed & ((1L << 48) - 1)), "structure seed for " + seed);
            assertEquals(List.of(seed), result.worldSeeds(), "world seed for " + seed);
        }
    }

    @Test
    void cracksWithFiveStructures() {
        Random random = new Random(4);
        long seed = random.nextLong();
        List<Observation> obs = randomObservations(seed, 5, random);
        long start = System.nanoTime();
        SeedCracker.Result result = SeedCracker.crack(obs, BiomeManager.obfuscateSeed(seed));
        System.out.printf("5 structures: %d candidates, %.1f s%n", result.structureSeeds().size(), (System.nanoTime() - start) / 1e9);
        assertEquals(List.of(seed), result.worldSeeds());
    }

    @Test
    void cracksFromShipwrecksOnly() {
        Random random = new Random(6);
        long seed = random.nextLong();
        List<Observation> obs = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            obs.add(place(seed, StructureType.SHIPWRECK, random.nextInt(40) - 20, random.nextInt(40) - 20));
        }
        long start = System.nanoTime();
        SeedCracker.Result result = SeedCracker.crack(obs, BiomeManager.obfuscateSeed(seed));
        System.out.printf("6 shipwrecks: %d candidates, %.1f s%n", result.structureSeeds().size(), (System.nanoTime() - start) / 1e9);
        assertEquals(List.of(seed), result.worldSeeds());
    }

    @Test
    void wrongDataFindsNothing() {
        Random random = new Random(5);
        long seed = random.nextLong();
        List<Observation> obs = new ArrayList<>(randomObservations(seed, 5, random));
        Observation last = obs.remove(obs.size() - 1);
        obs.add(new Observation(last.type(), last.chunkX() + (last.offsetX() == 0 ? 1 : -1), last.chunkZ()));
        assertEquals(List.of(), SeedCracker.crack(obs, BiomeManager.obfuscateSeed(seed)).worldSeeds());
    }
}
