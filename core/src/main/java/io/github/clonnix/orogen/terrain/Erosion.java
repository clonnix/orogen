package io.github.clonnix.orogen.terrain;

/**
 * Cuts branching gullies and ridges into slopes, like water does over time, without simulating any water.
 *
 * <p>Each layer draws waves that run down the slope at that place. The next, smaller layer looks at the slope including those
 * waves, so its gullies run into the bigger ones. Every point can be worked out alone, so there are no seams between chunks.
 */
final class Erosion {
    private static final double TWO_PI = 2 * Math.PI;

    /** How deep a gully is compared to its width. */
    private static final double DEPTH = 0.135;

    private final Noise noise;
    private final double strength;
    private final double gullyWidth;
    private final int layers;

    Erosion(Noise noise, double strength, double gullyWidth, int layers) {
        this.noise = noise;
        this.strength = strength;
        this.gullyWidth = gullyWidth;
        this.layers = layers;
    }

    /**
     * @param slopeX how many blocks the ground rises per block to the east
     * @param slopeZ how many blocks the ground rises per block to the south
     * @param ridge  how far this place is up its mountain, from -1 in the valley to 1 at the top. Tops and valley floors are
     *               too flat to have a direction, so they get this instead of a gully.
     * @return how many blocks the ground has to change
     */
    double at(double x, double z, double slopeX, double slopeZ, double ridge) {
        double change = 0;
        double width = gullyWidth;
        double layerStrength = strength;
        double open = 1;

        for (int layer = 0; layer < layers; layer++) {
            double steepness = Math.sqrt(slopeX * slopeX + slopeZ * slopeZ);

            if (steepness < 1e-6) {
                break;
            }

            double sideX = -slopeZ / steepness;
            double sideZ = slopeX / steepness;
            double frequency = 1 / width;
            double px = x * frequency;
            double pz = z * frequency;
            int cellX = Noise.floor(px);
            int cellZ = Noise.floor(pz);
            double height = 0;
            double sideways = 0;
            double total = 0;

            for (int i = -1; i <= 1; i++) {
                for (int j = -1; j <= 1; j++) {
                    int hash = noise.hash(cellX + i + layer * 1013, cellZ + j - layer * 2029);
                    double dx = px - (cellX + i + 0.5 + ((hash & 0xFFFF) / 65535.0 - 0.5) * 0.7);
                    double dz = pz - (cellZ + j + 0.5 + ((hash >>> 16) / 65535.0 - 0.5) * 0.7);
                    double distance = dx * dx + dz * dz;

                    if (distance >= 1.32) {
                        continue;
                    }

                    double fade = 1 - distance / 1.32;
                    double weight = fade * fade * fade;
                    double angle = (dx * sideX + dz * sideZ) * TWO_PI;
                    height += Math.cos(angle) * weight;
                    sideways -= Math.sin(angle) * weight;
                    total += weight;
                }
            }

            if (total > 1e-9) {
                // Without this, places between two waves that cancel each other out would be flat.
                double length = Math.max(Math.sqrt(height * height + sideways * sideways), total * 0.5);
                height /= length;
                sideways /= length;
            }

            double reach = Noise.smoothstep(0.0, 0.8, steepness);
            double depth = layerStrength * width * DEPTH * open;
            change += Noise.lerp(reach, ridge, height) * depth * (0.25 + 0.75 * reach);

            double slope = sideways * TWO_PI * frequency * depth * reach;
            slopeX += slope * sideX * 0.6;
            slopeZ += slope * sideZ * 0.6;
            ridge = Noise.lerp(reach, ridge, height);
            // Water collects in the bottom of a gully and smooths it, so small gullies only stay sharp higher up.
            open *= Noise.lerp(reach, 1, 0.25 + 0.75 * Noise.smoothstep(-0.9, 0.5, height));
            width *= 0.5;
            layerStrength *= 0.92;
        }

        return change;
    }
}
