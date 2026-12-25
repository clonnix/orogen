package io.github.clonnix.orogen.terrain;

import static io.github.clonnix.orogen.terrain.Noise.lerp;
import static io.github.clonnix.orogen.terrain.Noise.smoothstep;

import io.github.clonnix.orogen.planet.Planet;

/**
 * Which rock lies where, from the history of the planet: volcanoes, folded mountains, or the floor of an old sea. One kind goes
 * over into the next, because a sudden change of hardness would show as a wall.
 */
final class Geology {
    /** The numbers are how steep ground of this rock gets, compared to normal. */
    private static final double GRANITE = 1.35;
    private static final double SLATE = 0.72;
    private static final double VOLCANIC = 1.05;
    private static final double WET_LIMESTONE = 0.82;
    private static final double DRY_LIMESTONE = 1.25;

    /** @param layered how much the rock lies in layers that make ledges, from 0 to 1 */
    record Bedrock(Rock rock, double hardness, double layered, double limestone) {
    }

    private final Noise regions;

    Geology(long seed) {
        regions = new Noise(seed, 50);
    }

    /** @param planet null in worlds without one, where only noise decides */
    Bedrock at(double x, double z, Planet.Place planet) {
        double region = regions.layered(x / 1500, z / 1500, 2, 0.4);
        double volcanic;
        double folded;
        double granite;
        double dry = 0;

        if (planet == null) {
            volcanic = smoothstep(-0.18, -0.26, region);
            folded = smoothstep(0.06, -0.02, region);
            granite = smoothstep(0.2, 0.28, region);
        } else {
            volcanic = smoothstep(0.2, 0.36, planet.volcanoes + 0.3 * region);
            folded = smoothstep(0.17, 0.33, planet.oldMountains + 0.4 * region);
            // Granite comes up in the middle of folded land, and in the oldest parts of a continent.
            granite = lerp(folded, smoothstep(0.13, 0.27, region), smoothstep(-0.02, 0.12, region));
            dry = smoothstep(1.1, 0.6, planet.wetness());
        }

        double soft = 1 - granite;
        double limestone = (1 - volcanic) * (1 - folded) * soft;
        double slate = (1 - volcanic) * folded * soft;
        double hard = (1 - volcanic) * granite;
        double hardness = volcanic * VOLCANIC + hard * GRANITE + slate * SLATE + limestone * lerp(dry, WET_LIMESTONE, DRY_LIMESTONE);
        double layered = 0.8 * volcanic + 0.25 * hard + 0.45 * slate + limestone;
        double most = Math.max(Math.max(volcanic, hard), Math.max(slate, limestone));
        Rock rock = most == volcanic ? Rock.VOLCANIC : most == hard ? Rock.GRANITE : most == slate ? Rock.SLATE : Rock.LIMESTONE;
        return new Bedrock(rock, hardness, layered, limestone);
    }
}
