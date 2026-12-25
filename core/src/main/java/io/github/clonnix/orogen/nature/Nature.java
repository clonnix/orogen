package io.github.clonnix.orogen.nature;

import io.github.clonnix.orogen.terrain.Ground;
import io.github.clonnix.orogen.terrain.Setting;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;

import java.util.Map;
import java.util.SplittableRandom;

/**
 * Decides what grows and lies where, like in nature: by warmth, rain, height, sun, slope and water.
 *
 * <p>Going up a mountain, broad trees are followed by conifers, then by dwarf trees, and then by nothing. Willows stand at
 * rivers, pines on dry and rocky ground, and every forest has clearings.
 */
public final class Nature {
    private static final int CHUNK = 16;
    /** One tree at most is tried in every square of this size. */
    private static final int SPACING = 4;
    /** Where the last upright trees stand, and the last dwarf trees. See {@link Ground#cold}. */
    private static final double TREE_LINE = 0.62;
    private static final double DWARF_LINE = 0.8;
    /** Where Minecraft has savanna or jungle, and from where it only has deserts. */
    private static final double WARM = 0.2;
    private static final double DESERT = 0.55;

    private final Terrain terrain;
    private final long seed;
    private final Patches clearings;
    private final Patches groves;
    private final double density;
    private final double treeSize;
    private final double fallenWood;
    private final double undergrowth;
    private final double boulders;

    /** Smooth random areas. */
    private interface Patches {
        double at(double x, double z);
    }

    public Nature(Terrain terrain, long seed, TerrainSettings settings) {
        this.terrain = terrain;
        this.seed = seed;
        this.clearings = (x, z) -> terrain.patches(0, x / 95, z / 95);
        this.groves = (x, z) -> terrain.patches(1, x / 160, z / 160);
        this.density = settings.get(Setting.FOREST_DENSITY);
        this.treeSize = settings.get(Setting.TREE_SIZE);
        this.fallenWood = settings.get(Setting.FALLEN_WOOD);
        this.undergrowth = settings.get(Setting.UNDERGROWTH);
        this.boulders = settings.get(Setting.BOULDERS);
    }

    private SplittableRandom random(int chunkX, int chunkZ, int kind) {
        return new SplittableRandom(seed ^ chunkX * 0x9E3779B97F4A7C15L ^ chunkZ * 0xC2B2AE3D27D4EB4FL ^ kind * 0x165667B19E3779F9L);
    }

    /** What stands at a place, or null, and how likely that is. */
    private record Choice(TreeKind kind, double chance) {
        static final Choice NOTHING = new Choice(null, 0);
    }

    public void plant(int chunkX, int chunkZ, Scenery scenery) {
        SplittableRandom random = random(chunkX, chunkZ, 1);

        for (int i = 0; i < CHUNK; i += SPACING) {
            for (int j = 0; j < CHUNK; j += SPACING) {
                int x = chunkX * CHUNK + i + random.nextInt(SPACING);
                int z = chunkZ * CHUNK + j + random.nextInt(SPACING);
                double size = random.nextDouble();
                double luck = random.nextDouble();
                long shape = random.nextLong();

                if (!scenery.isWild(x, z)) {
                    continue;
                }

                Choice choice = this.choose(x, z, new SplittableRandom(shape), scenery.soil(x, z));

                if (choice.kind != null && luck < choice.chance * density) {
                    this.grow(choice.kind, x, z, size, new SplittableRandom(shape + 1), scenery);
                }
            }
        }

        this.layLogs(chunkX, chunkZ, scenery);
        this.coverGround(chunkX, chunkZ, scenery);
        this.layBridge(chunkX, chunkZ, scenery);
    }

    private Choice choose(int x, int z, SplittableRandom random, Scenery.Soil soil) {
        if (soil == Scenery.Soil.NONE || soil == Scenery.Soil.ROCK) {
            return Choice.NOTHING;
        }

        Ground ground = terrain.block(x, z);
        double steep = terrain.steepness(x, z);
        double warm = ground.temperature;
        double rain = ground.humidity;
        double cold = ground.cold;
        double dice = random.nextDouble();
        double above = ground.height - Terrain.SEA_LEVEL;

        if (steep > 1.9 || cold > DWARF_LINE) {
            return Choice.NOTHING;
        }

        // Palms where warm beaches begin to be land.
        if (soil == Scenery.Soil.SAND) {
            boolean oasis = warm > WARM + 0.05 && above < 7 && (ground.inland < 0.05 || ground.riverEdge < 30);
            return oasis ? new Choice(TreeKind.PALM, 0.05) : Choice.NOTHING;
        }

        if (soil == Scenery.Soil.GRAVEL) {
            return above > 1 && cold < TREE_LINE ? new Choice(warm < 0.1 ? TreeKind.PINE : TreeKind.BUSH, 0.03) : Choice.NOTHING;
        }

        // Few trees survive between the last forest and the bare top.
        if (cold > TREE_LINE) {
            double left = (DWARF_LINE - cold) / (DWARF_LINE - TREE_LINE);
            return new Choice(TreeKind.DWARF, 0.28 * left);
        }

        double open = clearings.at(x, z);
        double grove = groves.at(x, z);
        // Rain decides how much forest there is. Mountains catch more of it than flat land.
        double forest = smooth(-0.45, 0.3, rain + 0.5 * Math.min(0.6, cold) + 0.12 * Math.min(1, steep));
        forest *= smooth(-0.42 - 0.3 * forest, 0.05, open + 0.3 * forest);
        forest *= 1 - 0.6 * smooth(0.9, 1.7, steep);

        // Room to build a first house. The middle of the world is where players start.
        double fromStart = Math.sqrt((double) x * x + (double) z * z);
        forest *= 0.3 + 0.7 * smooth(60, 220, fromStart + 70 * groves.at(x * 3.0, z * 3.0));
        // Even a rain forest has more open places than trunks standing side by side.
        forest *= 0.72;

        boolean wet = ground.riverEdge < 20 && above < 9;

        if (wet && warm > -0.3 && warm < WARM + 0.1 && cold < 0.35) {
            return new Choice(dice < 0.55 ? TreeKind.WILLOW : dice < 0.8 ? TreeKind.BIRCH : TreeKind.BUSH, 0.1 + 0.12 * forest);
        }

        // Rocky and steep places are for trees that need little.
        if (steep > 1.1 && warm < WARM && dice < 0.65) {
            return new Choice(cold > 0.45 ? TreeKind.FIR : TreeKind.PINE, 0.05 + 0.2 * forest);
        }

        if (dice < 0.02 && forest > 0.3) {
            return new Choice(TreeKind.DEAD, 0.3);
        }

        // Conifers need less warmth, so they take over higher up and in cold land.
        double conifers = Math.max(smooth(0.22, 0.42, cold + grove * 0.12), smooth(-0.05, -0.32, warm + grove * 0.12));

        if (random.nextDouble() < conifers) {
            boolean high = cold > 0.48 || warm < -0.6;
            // The forest gets thinner towards the tree line.
            double chance = (0.06 + 0.42 * forest) * (1 - 0.65 * smooth(TREE_LINE - 0.14, TREE_LINE, cold));

            if (rain < -0.25 || dice < 0.12) {
                return new Choice(TreeKind.PINE, chance * 0.7);
            }

            return new Choice(high ? dice < 0.8 ? TreeKind.FIR : TreeKind.SPRUCE : dice < 0.72 ? TreeKind.SPRUCE
                    : dice < 0.9 ? TreeKind.FIR : TreeKind.BIRCH, chance);
        }

        // Only small, tough trees at the edge of a desert.
        if (warm > DESERT) {
            return new Choice(dice < 0.3 ? TreeKind.ACACIA : TreeKind.BUSH, 0.015);
        }

        if (warm > WARM) {
            double dry = 1 - 0.85 * smooth(DESERT - 0.13, DESERT, warm);

            if (rain < -0.1) {
                return new Choice(dice < 0.7 ? TreeKind.ACACIA : TreeKind.BUSH, 0.035 * dry);
            }

            // Like around the Mediterranean Sea.
            if (rain < 0.1) {
                return new Choice(dice < 0.35 ? TreeKind.CYPRESS : dice < 0.55 ? TreeKind.PINE : dice < 0.75 ? TreeKind.OAK : TreeKind.BUSH,
                        (0.03 + 0.14 * forest) * dry);
            }

            return new Choice(dice < 0.14 ? TreeKind.KAPOK : dice < 0.68 ? TreeKind.JUNGLE : TreeKind.BUSH, (0.12 + 0.45 * forest) * dry);
        }

        // Old trees stand alone, because nothing grows in their shade.
        if (dice < 0.05) {
            return new Choice(TreeKind.OLD_OAK, 0.08 + 0.35 * forest);
        }

        double chance = 0.012 + 0.27 * forest;

        if (grove > 0.24) {
            return new Choice(dice < 0.85 ? TreeKind.BIRCH : TreeKind.BUSH, chance * 1.25);
        }

        if (rain > 0.1 && grove < 0) {
            return new Choice(dice < 0.68 ? TreeKind.BEECH : dice < 0.85 ? TreeKind.OAK : TreeKind.BUSH, chance);
        }

        return new Choice(dice < 0.66 ? TreeKind.OAK : dice < 0.76 ? TreeKind.BIRCH : dice < 0.82 ? TreeKind.BEECH : TreeKind.BUSH, chance);
    }

    private static double smooth(double from, double to, double value) {
        double part = Math.max(0, Math.min(1, (value - from) / (to - from)));
        return part * part * (3 - 2 * part);
    }

    private void grow(TreeKind kind, int x, int z, double luck, SplittableRandom random, Scenery scenery) {
        // More small trees than large ones, unless the player wants it differently.
        double size = Math.pow(luck, 2.4 - 2.6 * treeSize * 0.8);
        Ground ground = terrain.block(x, z);

        // Valleys are sheltered and have deep soil. High up and on slopes, trees stay small.
        if (kind != TreeKind.DWARF && kind != TreeKind.BUSH) {
            size *= 1 - 0.65 * smooth(0.25, TREE_LINE, ground.cold);
            size *= 1 - 0.4 * smooth(0.6, 1.5, terrain.steepness(x, z));
        }

        int y = scenery.surface(x, z);
        Tree tree = new Tree(kind, Math.max(0, Math.min(1, size)), random);

        // Trees do not grow through each other.
        int room = kind == TreeKind.OLD_OAK ? 4 : tree.height() > 18 ? 3 : 2;

        for (int i = -room; i <= room; i++) {
            for (int j = -room; j <= room; j++) {
                if (scenery.isLog(x + i, y + 1, z + j) || scenery.isLog(x + i, y + 3, z + j)) {
                    return;
                }
            }
        }

        for (int up = 0; up < Math.min(4, tree.height()); up++) {
            if (!scenery.isFreeForWood(x, y + up, z)) {
                return;
            }
        }

        for (Map.Entry<Tree.Place, Integer> log : tree.logs().entrySet()) {
            Tree.Place place = log.getKey();

            if (scenery.isFreeForWood(x + place.x(), y + place.y(), z + place.z())) {
                scenery.place(x + place.x(), y + place.y(), z + place.z(), kind.log, log.getValue());
            }
        }

        for (Map.Entry<Tree.Place, Integer> leaf : tree.leaves().entrySet()) {
            Tree.Place place = leaf.getKey();

            if (scenery.isFree(x + place.x(), y + place.y(), z + place.z())) {
                scenery.placeLeaves(x + place.x(), y + place.y(), z + place.z(), kind.leaves, leaf.getValue());
            }
        }

        this.changeSoil(kind, x, z, random, scenery);
    }

    /** Needles make the ground below conifers sour, and little grows in the shade of large trees. */
    private void changeSoil(TreeKind kind, int x, int z, SplittableRandom random, Scenery scenery) {
        boolean conifer = kind == TreeKind.SPRUCE || kind == TreeKind.FIR;
        boolean shady = kind == TreeKind.OLD_OAK || kind == TreeKind.BEECH || kind == TreeKind.KAPOK;

        if (!conifer && !shady || random.nextDouble() < 0.35) {
            return;
        }

        boolean moist = terrain.block(x, z).humidity > 0.25;

        for (int i = -3; i <= 3; i++) {
            for (int j = -3; j <= 3; j++) {
                if (i * i + j * j > random.nextDouble() * 12 || scenery.soil(x + i, z + j) != Scenery.Soil.EARTH) {
                    continue;
                }

                int y = scenery.surface(x + i, z + j);
                double dice = random.nextDouble();
                scenery.place(x + i, y - 1, z + j, conifer ? Material.PODZOL : moist && dice < 0.4 ? Material.MOSS : Material.COARSE_DIRT, 1);

                if (dice > 0.8 && scenery.isFree(x + i, y, z + j)) {
                    scenery.place(x + i, y, z + j, conifer ? Material.FERN : moist ? Material.MOSS_CARPET : Material.FERN, 1);
                }
            }
        }
    }

    /** Small plants, in drifts like in nature instead of spread out evenly. Minecraft adds its own grass in between. */
    private void coverGround(int chunkX, int chunkZ, Scenery scenery) {
        SplittableRandom random = random(chunkX, chunkZ, 4);
        int tries = (int) Math.round(150 * undergrowth);

        for (int i = 0; i < tries; i++) {
            int x = chunkX * CHUNK + random.nextInt(CHUNK);
            int z = chunkZ * CHUNK + random.nextInt(CHUNK);
            double luck = random.nextDouble();

            if (!scenery.isWild(x, z)) {
                continue;
            }

            Scenery.Soil soil = scenery.soil(x, z);
            int y = scenery.surface(x, z);
            Ground ground = terrain.block(x, z);

            if (ground.river && y < Terrain.SEA_LEVEL && y > Terrain.SEA_LEVEL - 7 && ground.temperature > -0.3) {
                // Lily pads need calm water: ponds, creeks, and the edge of a river.
                double calm = ground.riverEdge > 0 ? 0.5 : ground.riverSize < 0.4 ? 0.16 : ground.riverEdge > -6 ? 0.22 : 0;

                if (luck < calm * smooth(-0.1, 0.25, clearings.at(x * 6.0, z * 6.0) + 0.15)
                        && scenery.isFree(x, Terrain.SEA_LEVEL, z)) {
                    scenery.place(x, Terrain.SEA_LEVEL, z, Material.LILY_PAD, 1);
                }

                continue;
            }

            this.soften(x, y, z, soil, ground, random.nextDouble(), scenery);

            if (soil == Scenery.Soil.NONE || soil == Scenery.Soil.ROCK || !scenery.isFree(x, y, z)) {
                continue;
            }

            Material plant = this.smallPlant(x, z, soil, luck, random.nextDouble());

            if (plant == Material.REEDS) {
                int height = 1 + random.nextInt(3);

                for (int up = 0; up < height && scenery.isFree(x, y + up, z); up++) {
                    scenery.place(x, y + up, z, plant, 1);
                }
            } else if (plant != null) {
                scenery.place(x, y, z, plant, 1);
            }
        }
    }

    /** Banks are not lawns: moss and mud where it is wet and shady, and gravel where the water comes from mountains. */
    private void soften(int x, int y, int z, Scenery.Soil soil, Ground ground, double dice, Scenery scenery) {
        if (soil != Scenery.Soil.EARTH || ground.riverEdge > 9 || ground.height > Terrain.SEA_LEVEL + 3 || ground.cold > 0.3
                || dice > 0.5) {
            return;
        }

        double patch = clearings.at(x * 7.0 - 300, z * 7.0);
        Material bank = ground.mountain > 0.05 && patch < -0.1 ? Material.GRAVEL : ground.humidity < -0.1 ? Material.COARSE_DIRT
                : patch > 0.12 ? Material.MOSS : patch < -0.2 ? Material.MUD : null;

        if (bank != null) {
            scenery.place(x, y - 1, z, bank, 1);
        }
    }

    /** Now and then an old tree has fallen across a creek, which is a good way to the other side. */
    private void layBridge(int chunkX, int chunkZ, Scenery scenery) {
        SplittableRandom random = random(chunkX, chunkZ, 5);

        if (random.nextDouble() > 0.5 * fallenWood) {
            return;
        }

        int x = chunkX * CHUNK + random.nextInt(CHUNK);
        int z = chunkZ * CHUNK + random.nextInt(CHUNK);
        Ground ground = terrain.block(x, z);

        if (!ground.river || ground.riverSize > 0.5 || ground.riverEdge > 0 || ground.humidity < -0.1 || !scenery.isWild(x, z)) {
            return;
        }

        int axis = random.nextInt(2) * 2;
        int from = 0;
        int to = 0;

        while (from > -8 && terrain.block(x + (axis == 0 ? from : 0), z + (axis == 2 ? from : 0)).height < Terrain.SEA_LEVEL) {
            from--;
        }

        while (to < 8 && terrain.block(x + (axis == 0 ? to : 0), z + (axis == 2 ? to : 0)).height < Terrain.SEA_LEVEL) {
            to++;
        }

        int startX = x + (axis == 0 ? from : 0);
        int startZ = z + (axis == 2 ? from : 0);
        int endX = x + (axis == 0 ? to : 0);
        int endZ = z + (axis == 2 ? to : 0);
        int y = Math.max(scenery.surface(startX, startZ), scenery.surface(endX, endZ));

        // Both ends have to lie on a bank, and at about the same height.
        if (from == -8 || to == 8 || y > Terrain.SEA_LEVEL + 3
                || Math.abs(scenery.surface(startX, startZ) - scenery.surface(endX, endZ)) > 1) {
            return;
        }

        Material wood = ground.temperature < -0.2 ? Material.SPRUCE_LOG : ground.temperature > WARM ? Material.JUNGLE_LOG : Material.OAK_LOG;

        for (int i = from - 1; i <= to + 1; i++) {
            int logX = x + (axis == 0 ? i : 0);
            int logZ = z + (axis == 2 ? i : 0);

            if (scenery.isFree(logX, y, logZ)) {
                scenery.place(logX, y, logZ, wood, axis);

                if (random.nextDouble() < 0.35 && scenery.isFree(logX, y + 1, logZ)) {
                    scenery.place(logX, y + 1, logZ, Material.MOSS_CARPET, 1);
                }
            }
        }
    }

    private Material smallPlant(int x, int z, Scenery.Soil soil, double luck, double dice) {
        Ground ground = terrain.block(x, z);
        double warm = ground.temperature;
        double rain = ground.humidity;
        double above = ground.height - Terrain.SEA_LEVEL;
        boolean dry = warm > DESERT || warm > WARM && rain < -0.1;

        if (ground.cold > DWARF_LINE || warm < -0.6) {
            return null;
        }

        // Reeds and high grass stand along the water, where the ground is always wet.
        if (above < 2.5 && (ground.riverEdge < 40 || ground.inland < 0.03)) {
            if (warm > -0.35 && dice < 0.4) {
                return Material.REEDS;
            }

            return soil == Scenery.Soil.EARTH && luck < 0.6 ? Material.TALL_GRASS : null;
        }

        if (dry) {
            return luck < (soil == Scenery.Soil.SAND ? 0.012 : 0.05) ? Material.DEAD_BUSH
                    : soil == Scenery.Soil.EARTH && luck < 0.4 ? Material.GRASS : null;
        }

        if (soil != Scenery.Soil.EARTH) {
            return null;
        }

        double open = clearings.at(x, z);
        double shade = smooth(0.1, -0.05, -open) * smooth(-0.2, 0.2, rain);
        // Each kind of flower has its own drifts of about 30 blocks.
        double drift = clearings.at(x * 5.0 + 900, z * 5.0);
        boolean conifers = ground.cold > 0.35 || warm < -0.2;

        if (shade > 0.5) {
            if (conifers || rain > 0.3) {
                return luck < 0.28 ? dice < 0.35 ? Material.LARGE_FERN : Material.FERN
                        : rain > 0.35 && warm > 0 && luck > 0.985 ? Material.AZALEA : null;
            }

            return drift > 0.3 && luck < 0.35 ? Material.LILY_OF_THE_VALLEY : luck < 0.1 ? Material.FERN : null;
        }

        // Meadows. High up, summers are short and everything blooms at once.
        double blooming = ground.cold > 0.35 ? 0.3 : 0.16;

        if (Math.abs(drift) > 0.14 && luck < blooming) {
            double kind = groves.at(x * 1.7 - 500, z * 1.7);
            return drift > 0 ? kind > 0.1 ? Material.POPPY : kind > -0.12 ? Material.OXEYE_DAISY : Material.CORNFLOWER
                    : kind > 0.1 ? Material.AZURE_BLUET : kind > -0.12 ? Material.DANDELION : Material.ALLIUM;
        }

        return luck > 0.8 ? Material.TALL_GRASS : luck > 0.45 ? Material.GRASS : null;
    }

    private void layLogs(int chunkX, int chunkZ, Scenery scenery) {
        SplittableRandom random = random(chunkX, chunkZ, 2);

        if (random.nextDouble() > fallenWood * 0.55) {
            return;
        }

        int x = chunkX * CHUNK + random.nextInt(CHUNK);
        int z = chunkZ * CHUNK + random.nextInt(CHUNK);
        Ground ground = terrain.block(x, z);

        if (!scenery.isWild(x, z) || scenery.soil(x, z) != Scenery.Soil.EARTH || ground.humidity < -0.1
                || ground.cold > TREE_LINE || ground.temperature > 0.45) {
            return;
        }

        boolean conifer = ground.cold > 0.3 || ground.temperature < -0.2;
        Material wood = conifer ? Material.SPRUCE_LOG : ground.temperature > WARM && ground.humidity > 0.1 ? Material.JUNGLE_LOG
                : random.nextDouble() < 0.35 ? Material.BIRCH_LOG : Material.OAK_LOG;
        int axis = random.nextInt(2) * 2;
        int length = 3 + random.nextInt(7);

        for (int i = 0; i < length; i++) {
            int logX = x + (axis == 0 ? i : 0);
            int logZ = z + (axis == 2 ? i : 0);
            int y = scenery.surface(logX, logZ);

            // A log cannot lie in the air or go up a step.
            if (y != scenery.surface(x, z) || !scenery.isFree(logX, y, logZ) || scenery.soil(logX, logZ) != Scenery.Soil.EARTH) {
                return;
            }

            scenery.place(logX, y, logZ, wood, axis);
            double dice = random.nextDouble();

            if (dice < 0.4 && scenery.isFree(logX, y + 1, logZ)) {
                scenery.place(logX, y + 1, logZ, dice < 0.32 ? Material.MOSS_CARPET : Material.BROWN_MUSHROOM, 1);
            }
        }
    }

    /** Large stones: at the end of scree, left by old glaciers in cold land, or washed out by mountain rivers. */
    public void layBoulders(int chunkX, int chunkZ, Scenery scenery) {
        SplittableRandom random = random(chunkX, chunkZ, 3);

        for (int i = 0; i < 5; i++) {
            int x = chunkX * CHUNK + random.nextInt(CHUNK);
            int z = chunkZ * CHUNK + random.nextInt(CHUNK);
            double luck = random.nextDouble();
            double size = random.nextDouble();
            Ground ground = terrain.block(x, z);
            Scenery.Soil soil = scenery.soil(x, z);

            if (soil == Scenery.Soil.NONE || soil == Scenery.Soil.SAND && ground.temperature > 0.5) {
                continue;
            }

            double chance = 0.004;
            double scree = terrain.rocks().scree(x, z);

            if (scree > 0) {
                // The largest stones roll the farthest.
                chance = 0.2 + 0.35 * (1 - scree);
                size *= 1.1 - 0.6 * scree;
            } else if (ground.temperature < -0.25 || ground.cold > 0.35) {
                chance = 0.03;
            } else if (ground.riverEdge < 26 && ground.mountain > 0.05) {
                chance = 0.07;
            }

            if (luck < chance * boulders * 2) {
                this.layBoulder(x, z, 0.8 + 2.7 * size * size, random, scenery);
            }
        }
    }

    private void layBoulder(int x, int z, double radius, SplittableRandom random, Scenery scenery) {
        int y = scenery.surface(x, z) - (int) Math.round(radius * 0.35);
        double wideX = radius * (0.8 + 0.5 * random.nextDouble());
        double wideZ = radius * (0.8 + 0.5 * random.nextDouble());
        double high = radius * (0.7 + 0.4 * random.nextDouble());
        Material rock = terrain.rocks().at(x, y, z);
        boolean mossy = terrain.block(x, z).humidity > 0.05 && terrain.block(x, z).cold < 0.5;
        int reach = (int) Math.ceil(radius * 1.3);

        for (int i = -reach; i <= reach; i++) {
            for (int k = -reach; k <= reach; k++) {
                // Starts in the ground, so that it does not float on a slope.
                for (int j = -reach - 3; j <= reach; j++) {
                    double down = j < 0 ? j * 0.45 : j;
                    double distance = i * i / (wideX * wideX) + k * k / (wideZ * wideZ) + down * down / (high * high);

                    if (distance < 0.8 + 0.4 * random.nextDouble() && scenery.isFree(x + i, y + j, z + k)) {
                        scenery.place(x + i, y + j, z + k,
                                mossy && random.nextDouble() < 0.3 ? Material.MOSSY_COBBLESTONE : rock, 1);
                    }
                }
            }
        }
    }
}
