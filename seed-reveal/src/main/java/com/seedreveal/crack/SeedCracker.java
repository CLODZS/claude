package com.seedreveal.crack;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.IntStream;

/**
 * Recovers a world seed from structure positions plus the hashed seed the server sends.
 *
 * <p>Step 1: structure placement seeds a java.util.Random-style generator with
 * {@code regionX * 341873128712 + regionZ * 132897987541 + seed + salt}, which only uses
 * the lower 48 bits of the seed. Each structure's chunk inside its region is two
 * {@code nextInt(24)} results. Because 24 = 8 * 3, the lowest 3 bits of each result only
 * depend on the lowest 20 bits of the seed, so those 20 bits are searched first, then the
 * remaining 28 bits for each survivor. Only the "mod 3" part of each result says anything
 * about the upper 28 bits, so each structure narrows those by only a couple of bits.
 *
 * <p>Step 2: the server sends {@code sha256(seed)} (the "hashed seed") to every client.
 * Trying all 65,536 values for the top 16 bits against that hash gives the full seed.
 */
public final class SeedCracker {
    private static final long MULTIPLIER = 0x5DEECE66DL;
    private static final long ADDEND = 0xBL;
    private static final long MASK_48 = (1L << 48) - 1;
    private static final long REGION_X_MULTIPLIER = 341873128712L;
    private static final long REGION_Z_MULTIPLIER = 132897987541L;

    /**
     * Past this many 48-bit candidates the hash check (65,536 hashes each) would take too long.
     * The low 20 bits are pinned down after 3 or 4 structures; after that each structure only
     * narrows the rest by a couple of bits. In testing, 5 or 6 structures left 2,000 to 20,000
     * candidates, which took 15 to 70 seconds on 4 CPU cores.
     */
    public static final int MAX_STRUCTURE_SEEDS = 40_000;

    private SeedCracker() {
    }

    /** Result of a crack attempt. */
    public record Result(List<Long> structureSeeds, List<Long> worldSeeds, boolean tooManyCandidates) {
    }

    public static Result crack(List<Observation> observations, Long hashedSeed) {
        List<Long> structureSeeds = crackStructureSeeds(observations);
        if (structureSeeds.size() > MAX_STRUCTURE_SEEDS) {
            return new Result(structureSeeds, List.of(), true);
        }
        List<Long> worldSeeds = hashedSeed == null ? List.of() : matchHashedSeed(structureSeeds, hashedSeed);
        return new Result(structureSeeds, worldSeeds, false);
    }

    /** All 48-bit seeds that would place every observed structure where it was seen. */
    public static List<Long> crackStructureSeeds(List<Observation> observations) {
        if (observations.isEmpty()) {
            throw new IllegalArgumentException("Need at least one structure");
        }
        for (Observation o : observations) {
            if (!o.isPossible()) {
                return List.of();
            }
        }

        // How many low bits we can search on their own: 17 (Random drops them) + the
        // power of two dividing the nextInt bound.
        int lowBits = 17;
        for (Observation o : observations) {
            lowBits = Math.max(lowBits, 17 + Integer.numberOfTrailingZeros(o.type().spread()));
        }
        final int lowBitCount = Math.min(lowBits, 48);
        final long lowMask = (1L << lowBitCount) - 1;
        final Observation[] obs = observations.toArray(new Observation[0]);

        // Step 1a: search the low bits.
        List<Long> lowCandidates = new ArrayList<>();
        for (long low = 0; low <= lowMask; low++) {
            if (lowBitsMatch(low, lowMask, obs)) {
                lowCandidates.add(low);
            }
        }

        // Step 1b: search the high bits for each surviving low part, in parallel.
        ConcurrentLinkedQueue<Long> found = new ConcurrentLinkedQueue<>();
        final int highBitCount = 48 - lowBitCount;
        final int chunks = 1 << Math.min(highBitCount, 12);
        final long perChunk = (1L << highBitCount) / chunks;
        for (long low : lowCandidates) {
            IntStream.range(0, chunks).parallel().forEach(chunk -> {
                long start = chunk * perChunk;
                long end = start + perChunk;
                for (long high = start; high < end; high++) {
                    long seed = (high << lowBitCount) | low;
                    if (fullMatch(seed, obs)) {
                        found.add(seed);
                    }
                }
            });
        }

        List<Long> result = new ArrayList<>(found);
        result.sort(Long::compare);
        return result;
    }

    /** Full 64-bit seeds whose lower 48 bits are a structure seed and whose hash matches. */
    public static List<Long> matchHashedSeed(List<Long> structureSeeds, long hashedSeed) {
        ConcurrentLinkedQueue<Long> found = new ConcurrentLinkedQueue<>();
        ThreadLocal<MessageDigest> sha = ThreadLocal.withInitial(SeedCracker::newSha256);
        ThreadLocal<ByteBuffer> buffer = ThreadLocal.withInitial(() -> ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN));
        for (long structureSeed : structureSeeds) {
            IntStream.range(0, 1 << 16).parallel().forEach(top -> {
                long seed = ((long) top << 48) | structureSeed;
                if (hash(sha.get(), buffer.get(), seed) == hashedSeed) {
                    found.add(seed);
                }
            });
        }
        return new ArrayList<>(found);
    }

    /**
     * The same value as Minecraft's {@code BiomeManager.obfuscateSeed}: the first 8 bytes,
     * little-endian, of SHA-256 over the seed written little-endian.
     */
    public static long hashSeed(long seed) {
        return hash(newSha256(), ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN), seed);
    }

    private static long hash(MessageDigest sha, ByteBuffer buffer, long seed) {
        buffer.clear();
        buffer.putLong(seed);
        byte[] digest = sha.digest(buffer.array());
        return ByteBuffer.wrap(digest, 0, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long scramble(long seed, Observation o) {
        long value = o.regionX() * REGION_X_MULTIPLIER + o.regionZ() * REGION_Z_MULTIPLIER + seed + o.type().salt;
        return (value ^ MULTIPLIER) & MASK_48;
    }

    private static boolean lowBitsMatch(long low, long lowMask, Observation[] obs) {
        for (Observation o : obs) {
            int bound = o.type().spread();
            int k = Integer.numberOfTrailingZeros(bound);
            if (k == 0) {
                continue;
            }
            int kMask = (1 << k) - 1;
            long state = scramble(low, o) & lowMask;
            state = (state * MULTIPLIER + ADDEND) & lowMask;
            if ((((int) (state >>> 17)) & kMask) != (o.offsetX() & kMask)) {
                return false;
            }
            state = (state * MULTIPLIER + ADDEND) & lowMask;
            if ((((int) (state >>> 17)) & kMask) != (o.offsetZ() & kMask)) {
                return false;
            }
        }
        return true;
    }

    private static boolean fullMatch(long seed, Observation[] obs) {
        for (Observation o : obs) {
            long[] state = {scramble(seed, o)};
            int bound = o.type().spread();
            if (nextInt(state, bound) != o.offsetX() || nextInt(state, bound) != o.offsetZ()) {
                return false;
            }
        }
        return true;
    }

    /** java.util.Random#nextInt(int), which Minecraft's LegacyRandomSource matches. */
    static int nextInt(long[] state, int bound) {
        if ((bound & -bound) == bound) {
            return (int) ((bound * (long) next31(state)) >> 31);
        }
        int bits;
        int value;
        do {
            bits = next31(state);
            value = bits % bound;
        } while (bits - value + (bound - 1) < 0);
        return value;
    }

    private static int next31(long[] state) {
        state[0] = (state[0] * MULTIPLIER + ADDEND) & MASK_48;
        return (int) (state[0] >>> 17);
    }
}
