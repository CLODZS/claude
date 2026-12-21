package com.seedreveal.crack;

/**
 * Structures whose position depends only on the lower 48 bits of the world seed
 * and which the client can recognise from their blocks.
 *
 * Values come from data/minecraft/worldgen/structure_set/*.json in Minecraft 26.2.
 * All of these use linear "random_spread" placement with no frequency reduction.
 */
public enum StructureType {
    DESERT_PYRAMID("desert pyramid", 32, 8, 14357617),
    JUNGLE_TEMPLE("jungle temple", 32, 8, 14357619),
    SWAMP_HUT("swamp hut", 32, 8, 14357620),
    SHIPWRECK("shipwreck", 24, 4, 165745295);

    public final String displayName;
    public final int spacing;
    public final int separation;
    public final int salt;

    StructureType(String displayName, int spacing, int separation, int salt) {
        this.displayName = displayName;
        this.spacing = spacing;
        this.separation = separation;
        this.salt = salt;
    }

    /** The bound passed to nextInt when picking the chunk inside a region. */
    public int spread() {
        return spacing - separation;
    }
}
