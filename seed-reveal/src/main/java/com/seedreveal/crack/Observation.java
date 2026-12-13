package com.seedreveal.crack;

/** A structure the player has seen, identified by the chunk it starts in. */
public record Observation(StructureType type, int chunkX, int chunkZ) {

    public int regionX() {
        return Math.floorDiv(chunkX, type.spacing);
    }

    public int regionZ() {
        return Math.floorDiv(chunkZ, type.spacing);
    }

    public int offsetX() {
        return chunkX - regionX() * type.spacing;
    }

    public int offsetZ() {
        return chunkZ - regionZ() * type.spacing;
    }

    /** A real structure always starts in the first {@code spread} chunks of its region. */
    public boolean isPossible() {
        return offsetX() < type.spread() && offsetZ() < type.spread();
    }
}
