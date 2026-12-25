package io.github.clonnix.orogen.terrain;

/** Paints the world from above, with light from the north-west so that mountains and gullies stand out. */
public final class MapPainter {
    /** Farther out than this, a map would need hundreds of simulated tiles. */
    private static final double MOST_EXACT = 32;

    /** Colors are 0xRRGGBB. */
    public record Row(int[] colors, float[] heights) {
    }

    private final Terrain terrain;
    private final double middleX;
    private final double middleZ;
    private final int size;
    private final double blocksPerPixel;
    private final boolean exact;

    /** @param exact false for a map that is done at once, but that has slightly different valleys */
    public MapPainter(Terrain terrain, double middleX, double middleZ, int size, double blocksPerPixel, boolean exact) {
        this.terrain = terrain;
        this.middleX = middleX;
        this.middleZ = middleZ;
        this.size = size;
        this.blocksPerPixel = blocksPerPixel;
        this.exact = exact && canBeExact(blocksPerPixel);
    }

    public static boolean canBeExact(double blocksPerPixel) {
        return blocksPerPixel <= MOST_EXACT;
    }

    /** Rows can be painted at the same time. */
    public Row row(int row) {
        Ground[] here = grounds(row);
        Ground[] below = grounds(row + 1);
        int[] colors = new int[size];
        float[] heights = new float[size];

        for (int i = 0; i < size; i++) {
            double slopeX = (here[i + 1].height - here[i].height) / blocksPerPixel * 1.3;
            double slopeZ = (below[i].height - here[i].height) / blocksPerPixel * 1.3;
            double light = ((slopeX + slopeZ) * 0.6 + 0.75) / Math.sqrt(1 + slopeX * slopeX + slopeZ * slopeZ);
            colors[i] = color(here[i], 0.35 + 0.85 * light);
            heights[i] = (float) here[i].height;
        }

        return new Row(colors, heights);
    }

    private Ground[] grounds(int row) {
        Ground[] grounds = new Ground[size + 1];

        for (int i = 0; i <= size; i++) {
            double x = middleX + (i - size / 2.0) * blocksPerPixel;
            double z = middleZ + (row - size / 2.0) * blocksPerPixel;
            grounds[i] = exact ? terrain.at(x, z) : terrain.roughly(x, z);
        }

        return grounds;
    }

    static int color(Ground ground, double light) {
        if (ground.height < Terrain.SEA_LEVEL) {
            double depth = Math.min(1, (Terrain.SEA_LEVEL - ground.height) / 55);
            return mix(70 - 50 * depth, 140 - 90 * depth, 200 - 80 * depth, 1 + (light - 1) * 0.4);
        }

        boolean beach = ground.continentalness == -0.15;
        boolean snow = ground.erosion == -0.9 || ground.temperature < -0.45;

        if (beach) {
            return mix(222, 208, 160, light);
        }

        if (snow) {
            return ground.steepness > 1.05 ? mix(150, 150, 155, light) : mix(238, 242, 248, light);
        }

        if (ground.temperature > 0.55 && ground.humidity < 0.1) {
            return mix(214, 190, 130, light);
        }

        if (ground.steepness > 0.9) {
            return mix(140, 136, 128, light);
        }

        double wet = (ground.humidity + 1) / 2;
        return mix(150 - 85 * wet, 165 - 40 * wet, 85 - 30 * wet, light);
    }

    private static int mix(double red, double green, double blue, double light) {
        return part(red * light) << 16 | part(green * light) << 8 | part(blue * light);
    }

    private static int part(double value) {
        return (int) Math.max(0, Math.min(255, value));
    }
}
