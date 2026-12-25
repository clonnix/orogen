package io.github.clonnix.orogen.terrain;

/** What the terrain is like at one place. The last eight numbers are what Minecraft picks biomes with. */
public final class Ground {
    public double height;
    /** Blocks that the ground goes up or down per block. */
    public double steepness;
    /** Below 0 is ocean. */
    public double inland;
    /** How much this place belongs to a mountain range, from 0 to 1. */
    public double mountain;
    /** Blocks to the middle of the nearest river. */
    public double riverDistance;
    public boolean river;

    public double continentalness;
    public double erosion;
    public double weirdness;
    public double temperature;
    public double humidity;
}
