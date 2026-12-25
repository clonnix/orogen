package io.github.clonnix.orogen.terrain;

import static io.github.clonnix.orogen.terrain.Noise.smoothstep;

import io.github.clonnix.orogen.nature.Material;

/** Which rock shows on steep ground. Every region has its own kinds, in layers that are as tilted as its ledges. */
public final class Rocks {
    /** Hard rock from deep below, in big, irregular bodies. */
    private static final Material[] GRANITE =
            {Material.STONE, Material.GRANITE, Material.STONE, Material.DIORITE, Material.ANDESITE, Material.STONE, Material.GRANITE};
    /** From the floor of an old sea, with light bands. */
    private static final Material[] LIMESTONE =
            {Material.STONE, Material.DIORITE, Material.STONE, Material.ANDESITE, Material.CALCITE, Material.STONE, Material.DIORITE};
    /** Mud that was pressed together, and ash. */
    private static final Material[] SLATE =
            {Material.STONE, Material.TUFF, Material.ANDESITE, Material.STONE, Material.TUFF, Material.ANDESITE, Material.STONE};
    /** From volcanoes. */
    private static final Material[] VOLCANIC =
            {Material.ANDESITE, Material.TUFF, Material.STONE, Material.ANDESITE, Material.BASALT, Material.STONE, Material.TUFF};
    private static final Material[] DESERT =
            {Material.SANDSTONE, Material.TERRACOTTA, Material.SANDSTONE, Material.GRANITE, Material.SANDSTONE, Material.TERRACOTTA};

    private final Terrain terrain;
    private final Noise regions;
    private final Noise bends;
    private final Noise grains;
    private final double colors;
    private final double limit;

    Rocks(Terrain terrain, long seed, TerrainSettings settings) {
        this.terrain = terrain;
        this.regions = new Noise(seed, 50);
        this.bends = new Noise(seed, 51);
        this.grains = new Noise(seed, 52);
        this.colors = settings.get(Setting.ROCK_COLORS);
        double bare = settings.get(Setting.BARE_ROCK);
        this.limit = bare == 0 ? Double.MAX_VALUE : 2.1 - 1.5 * bare;
    }

    /** How steep ground has to be, in blocks up per block, to be bare rock. */
    public double limit() {
        return limit;
    }

    public Material at(int x, int y, int z) {
        double depth = y + 0.05 * x - 0.035 * z + 9 * bends.layered(x / 110.0, z / 110.0, 3, 0.5)
                + 1.6 * grains.solid(x / 7.0, y / 5.0, z / 7.0);
        // Some layers are thick and some are thin.
        int number = Noise.floor((depth + 5 * Math.sin(depth / 8.7) + 3 * Math.sin(depth / 3.9 + 2)) / 6);
        int hash = regions.hash(number, 13) >>> 4;
        boolean hot = hot(x, z);

        // Most of a mountain is plain stone. The setting decides how many layers are not. They also end somewhere to the side.
        double worn = 0.55 * grains.solid(x / 45.0, y / 18.0, z / 45.0) + 0.2 * grains.solid(x / 9.0, y / 6.0, z / 9.0);

        if (colors == 0 || (hash >>> 8 & 0xFF) / 255.0 + worn > 0.15 + 0.7 * colors) {
            return hot ? Material.SANDSTONE : Material.STONE;
        }

        Material[] kinds = hot ? DESERT : kinds(x, z);
        return kinds[hash % kinds.length];
    }

    private boolean hot(int x, int z) {
        // Minecraft has only deserts where it is this warm.
        return terrain.block(x, z).temperature > 0.55;
    }

    private Material[] kinds(int x, int z) {
        double region = regions.layered(x / 1500.0, z / 1500.0, 2, 0.4);
        Ground ground = terrain.block(x, z);

        if (ground.volcanic < 0) {
            return region < -0.22 ? VOLCANIC : region < 0.02 ? SLATE : region < 0.24 ? LIMESTONE : GRANITE;
        }

        if (ground.volcanic + 0.3 * region > 0.28) {
            return VOLCANIC;
        }

        // Mud that was folded into mountains becomes slate, with granite from below. Flat land that seas have covered has
        // limestone, and the oldest middle of a continent is bare granite again.
        if (ground.folded + 0.4 * region > 0.25) {
            return region > 0.05 ? GRANITE : SLATE;
        }

        return region > 0.2 ? GRANITE : LIMESTONE;
    }

    /**
     * Loose stones below a cliff, from 0 for none. Small ones stay close to the cliff at 1, and large ones roll the farthest,
     * towards 0.
     */
    public double scree(int x, int z) {
        double steep = terrain.steepness(x, z);

        // Stones do not stay on slopes of more than about 40 degrees.
        if (steep < 0.28 || steep > Math.min(limit, 1.15)) {
            return 0;
        }

        double upX = terrain.block(x + 6, z).height - terrain.block(x - 6, z).height;
        double upZ = terrain.block(x, z + 6).height - terrain.block(x, z - 6).height;
        double length = Math.sqrt(upX * upX + upZ * upZ);

        if (length < 1) {
            return 0;
        }

        for (int far = 8; far <= 32; far += 8) {
            int aboveX = x + (int) Math.round(upX / length * far);
            int aboveZ = z + (int) Math.round(upZ / length * far);

            if (terrain.steepness(aboveX, aboveZ) > Math.max(1.25, Math.min(limit, 1.6))) {
                double patchy = grains.layered(x / 26.0, z / 26.0, 3, 0.5) + 0.32;
                return patchy > far / 60.0 ? 1.1 - far / 36.0 : 0;
            }
        }

        return 0;
    }

    public Material screeAt(int x, int z, double scree) {
        double grain = (grains.hash(x, z) >>> 1) / (double) Integer.MAX_VALUE;
        double small = smoothstep(0.1, 0.9, scree);
        return grain < 0.25 + 0.5 * small ? Material.GRAVEL : grain < 0.78 ? Material.COBBLESTONE
                : terrain.block(x, z).humidity > 0.1 ? Material.MOSSY_COBBLESTONE : Material.ANDESITE;
    }
}
