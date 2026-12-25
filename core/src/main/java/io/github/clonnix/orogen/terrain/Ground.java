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
    /** How cold it is because of the height: 0 in valleys, and 1 where snow stays all year. */
    public double cold;
    /** From -1 for ground that faces the sun in the south to 1 for ground that faces north. */
    public double shade;

    /** What the history of the planet left in the rock, from 0 to about 1. Below 0 in worlds without a planet. */
    public double volcanic = -1;
    public double folded = -1;

    public double continentalness;
    public double erosion;
    public double weirdness;
    public double temperature;
    public double humidity;
}
