package com.seedreveal.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Places shipwrecks with Minecraft's own template code, then checks the matcher finds them. */
class ShipwreckMatcherTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Same settings as ShipwreckPieces.ShipwreckPiece#makeSettings. */
    private static StructurePlaceSettings settings(Rotation rotation) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(Mirror.NONE)
                .setRotationPivot(new BlockPos(4, 0, 15))
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
    }

    private static StructureTemplate gameTemplate(String name) throws Exception {
        try (InputStream in = ShipwreckMatcherTest.class.getResourceAsStream("/data/minecraft/structure/shipwreck/" + name + ".nbt")) {
            StructureTemplate template = new StructureTemplate();
            template.load(BuiltInRegistries.BLOCK, NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
            return template;
        }
    }

    /** Where the game would put every block of the template (minus air and structure blocks). */
    private static Map<BlockPos, Block> place(StructureTemplate template, ShipwreckMatcher.Template ours, BlockPos origin, Rotation rotation) {
        Map<BlockPos, Block> world = new HashMap<>();
        Set<Block> all = new HashSet<>();
        ours.blocks().forEach(all::addAll);
        for (Block block : all) {
            for (StructureTemplate.StructureBlockInfo info : template.filterBlocks(origin, settings(rotation), block)) {
                world.put(info.pos(), info.state().getBlock());
            }
        }
        return world;
    }

    private static ShipwreckMatcher.World world(Map<BlockPos, Block> blocks, BiPredicate<Integer, Integer> loaded) {
        return new ShipwreckMatcher.World() {
            @Override
            public boolean isLoaded(int chunkX, int chunkZ) {
                return loaded.test(chunkX, chunkZ);
            }

            @Override
            public Block getBlock(BlockPos pos) {
                return blocks.getOrDefault(pos, Blocks.WATER);
            }
        };
    }

    @Test
    void allTemplatesLoadAndHaveChests() {
        assertEquals(20, ShipwreckMatcher.templates().size());
        assertEquals(20, ShipwreckMatcher.templatesWithChests().size());
    }

    @Test
    void findsEveryTemplateInEveryRotationFromEveryChest() throws Exception {
        Random random = new Random(1);
        for (ShipwreckMatcher.Template ours : ShipwreckMatcher.templates()) {
            StructureTemplate template = gameTemplate(ours.name());
            for (Rotation rotation : Rotation.values()) {
                int chunkX = random.nextInt(2000) - 1000;
                int chunkZ = random.nextInt(2000) - 1000;
                BlockPos origin = new BlockPos(chunkX * 16, 40 + random.nextInt(30), chunkZ * 16);
                Map<BlockPos, Block> blocks = place(template, ours, origin, rotation);
                ShipwreckMatcher.World world = world(blocks, (x, z) -> true);
                for (BlockPos pos : blocks.keySet()) {
                    if (blocks.get(pos) == Blocks.CHEST) {
                        ShipwreckMatcher.Match m = ShipwreckMatcher.match(world, pos);
                        String what = ours.name() + " " + rotation;
                        assertEquals(ShipwreckMatcher.Outcome.FOUND, m.outcome(), what);
                        assertEquals(chunkX, m.chunkX(), what);
                        assertEquals(chunkZ, m.chunkZ(), what);
                    }
                }
            }
        }
    }

    @Test
    void waitsUntilEnoughOfTheShipHasLoaded() throws Exception {
        ShipwreckMatcher.Template ours = ShipwreckMatcher.templates().get(0);
        BlockPos origin = new BlockPos(160, 50, 320);
        Map<BlockPos, Block> blocks = place(gameTemplate(ours.name()), ours, origin, Rotation.CLOCKWISE_90);
        BlockPos chest = blocks.entrySet().stream().filter(e -> e.getValue() == Blocks.CHEST).findFirst().orElseThrow().getKey();
        int cx = chest.getX() >> 4;
        int cz = chest.getZ() >> 4;
        // Pretend only a 1-block-wide sliver is loaded: too little to decide.
        ShipwreckMatcher.Match m = ShipwreckMatcher.match(new ShipwreckMatcher.World() {
            @Override
            public boolean isLoaded(int chunkX, int chunkZ) {
                return chunkX == cx && chunkZ == cz;
            }

            @Override
            public Block getBlock(BlockPos pos) {
                return pos.equals(chest) ? Blocks.CHEST : Blocks.VOID_AIR;
            }
        }, chest);
        assertEquals(ShipwreckMatcher.Outcome.NEED_MORE_CHUNKS, m.outcome());
        // Once the neighbouring chunks arrive it is found.
        m = ShipwreckMatcher.match(world(blocks, (x, z) -> Math.abs(x - cx) <= 2 && Math.abs(z - cz) <= 2), chest);
        assertEquals(ShipwreckMatcher.Outcome.FOUND, m.outcome());
    }

    @Test
    void ignoresAChestThatIsNotInAShipwreck() {
        Map<BlockPos, Block> blocks = new HashMap<>();
        Random random = new Random(2);
        // A chest in a small oak-plank house, sitting on many chunk-aligned guesses.
        for (int i = 0; i < 2000; i++) {
            blocks.put(new BlockPos(random.nextInt(32), 60 + random.nextInt(8), random.nextInt(32)), Blocks.OAK_PLANKS);
        }
        int found = 0;
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                BlockPos chest = new BlockPos(x, 64, z);
                blocks.put(chest, Blocks.CHEST);
                if (ShipwreckMatcher.match(world(blocks, (cx, cz) -> true), chest).outcome() == ShipwreckMatcher.Outcome.FOUND) {
                    found++;
                }
                blocks.remove(chest);
            }
        }
        assertEquals(0, found);
    }
}
