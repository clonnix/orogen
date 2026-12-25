package io.github.clonnix.orogen.planet;

import static io.github.clonnix.orogen.terrain.Noise.clamp;

import io.github.clonnix.orogen.terrain.Noise;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The large shape of a world: where its continents, mountains, rivers and climates are, and why. North is towards negative z,
 * and walking far enough to the east leads back to the start.
 *
 * <p>The map is flat and the planet is not. Every part of the map has the right area, and right shapes at 37 degrees. Closer
 * to the poles everything is wider, and at the equator it is longer from north to south.
 *
 * <p>Calculated once for a seed, which takes about a second. Everything smaller than a few hundred blocks is added later.
 */
public final class Planet {
    /** Cells of the finished maps, which have a row for every latitude. */
    public static final int WIDTH = 512;
    public static final int HEIGHT = 256;
    private static final int CELLS = WIDTH * HEIGHT;

    /** The maps that are read at any place, in this order. */
    private static final int COAST = 0;
    private static final int MOUNTAINS = 1;
    private static final int OLD_MOUNTAINS = 2;
    private static final int VOLCANOES = 3;
    private static final int DEPTH = 4;
    private static final int TEMPERATURE = 5;
    private static final int SEASONS = 6;
    private static final int SUMMER_RAIN = 7;
    private static final int WINTER_RAIN = 8;
    private static final int WIND = 9;
    private static final int MAPS = 10;

    private static final int REMEMBERED = 3;
    private static final Map<Key, Planet> KNOWN = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Planet> eldest) {
            return size() > REMEMBERED;
        }
    };

    private record Key(long seed, double land) {
    }

    /** What the planet is like at one place. */
    public static final class Place {
        /** Cells to the coast, below 0 in the sea. */
        public double coast;
        /** From 0 for flat land to 1 for a young, high range. */
        public double mountains;
        /** Like {@link #mountains}, but for ranges that are mostly worn away. */
        public double oldMountains;
        public double volcanoes;
        /** Kilometers of water that the age of the ocean floor leads to. */
        public double depth;
        /** Mean of the year in degrees Celsius, at the height of the sea. */
        public double temperature;
        public double seasons;
        /** Millimeters per half of a year. */
        public double summerRain;
        public double winterRain;
        /** Meters per second to the east. */
        public double wind;

        /** Rain compared to what a place needs to not be dry. Deserts are below 0.5 and steppes below 1. */
        public double wetness() {
            return (summerRain + winterRain) / Koppen.dryLimit(temperature, summerRain, winterRain);
        }

        public Koppen koppen() {
            return Koppen.of(temperature, seasons, summerRain, winterRain);
        }
    }

    private final float[] maps = new float[CELLS * MAPS];
    private final int[] plates = new int[CELLS];
    private final Drainage rivers;
    /** Where the middle of the world is. */
    private final int startColumn;
    private final int startRow;

    /** @param land the part of the planet that is not covered by water, from 0 to 1 */
    public static Planet of(long seed, double land) {
        // Only one planet at a time, because several threads ask for the same one when a world is opened.
        synchronized (KNOWN) {
            return KNOWN.computeIfAbsent(new Key(seed, land), key -> new Planet(key.seed, key.land));
        }
    }

    Planet(long seed, double land) {
        // Shelves are continent as well, but under water.
        Tectonics tectonics = new Tectonics(seed, Math.min(0.92, land + 0.12));
        Noise edges = new Noise(seed, 61);
        double[] height = new double[CELLS];
        int[] cells = new int[CELLS];

        for (int row = 0; row < HEIGHT; row++) {
            double y = 1 - 2 * (row + 0.5) / HEIGHT;
            double flat = Math.sqrt(1 - y * y);

            for (int column = 0; column < WIDTH; column++) {
                double longitude = 2 * StrictMath.PI * column / WIDTH;
                double x = flat * StrictMath.cos(longitude);
                double z = flat * StrictMath.sin(longitude);
                // Hides the square cells of the simulation.
                double bend = 1.3 * Sphere.STEP;
                double bendX = bend * wobble(edges, x, y, z, 1.7);
                double bendY = bend * wobble(edges, x, y, z, 23.1);
                double bendZ = bend * wobble(edges, x, y, z, 51.9);
                int cell = row * WIDTH + column;
                cells[cell] = Sphere.cell(x + bendX, y + bendY, z + bendZ);
                plates[cell] = tectonics.plate[cells[cell]];
                // Slow movement deep below lifts some land and lowers other, so seas can cover the inside of a continent.
                double deep = 0.45 * edges.solid(x * 2.3 + 7, y * 2.3, z * 2.3) + 0.2 * edges.solid(x * 5.1, y * 5.1 + 9, z * 5.1);
                height[cell] = tectonics.height(cells[cell]) + deep;
            }
        }

        height = blurred(height, 1);
        double sea = seaLevel(height, land);
        boolean[] isLand = new boolean[CELLS];

        for (int cell = 0; cell < CELLS; cell++) {
            height[cell] -= sea;
            isLand[cell] = height[cell] > 0;
        }

        double[] toCoast = distanceToCoast(isLand);
        Climate climate = climate(isLand, height);

        store(COAST, blurred(toCoast, 1));
        store(MOUNTAINS, blurred(pick(tectonics.fold, cells), 2));
        store(OLD_MOUNTAINS, blurred(pick(tectonics.oldFold, cells), 2));
        store(VOLCANOES, blurred(pick(tectonics.fire, cells), 2));
        store(DEPTH, blurred(height, 1), -1);
        store(TEMPERATURE, wide(climate.temperature));
        store(SEASONS, wide(climate.seasons));
        store(SUMMER_RAIN, wide(climate.summerRain));
        store(WINTER_RAIN, wide(climate.winterRain));
        store(WIND, wide(climate.windEast));
        rivers = new Drainage(isLand, height, toCoast, pick(tectonics.fold, cells), climate, new Noise(seed, 62));
        int start = findStart();
        startColumn = start % WIDTH;
        startRow = start / WIDTH;
    }

    private static double wobble(Noise noise, double x, double y, double z, double shift) {
        return noise.solid(x * 9 + shift, y * 9, z * 9) + 0.6 * noise.solid(x * 21, y * 21 + shift, z * 21)
                + 0.4 * noise.solid(x * 47, y * 47, z * 47 + shift);
    }

    private static double[] pick(float[] values, int[] cells) {
        double[] result = new double[CELLS];

        for (int cell = 0; cell < CELLS; cell++) {
            result[cell] = values[cells[cell]];
        }

        return result;
    }

    private static int cell(int column, int row) {
        if (row < 0) {
            row = -1 - row;
            column += WIDTH / 2;
        } else if (row >= HEIGHT) {
            row = 2 * HEIGHT - 1 - row;
            column += WIDTH / 2;
        }

        return row * WIDTH + Math.floorMod(column, WIDTH);
    }

    private static double[] blurred(double[] values, int times) {
        for (int time = 0; time < times; time++) {
            double[] result = new double[CELLS];

            for (int row = 0; row < HEIGHT; row++) {
                for (int column = 0; column < WIDTH; column++) {
                    double sum = 0;

                    for (int i = -1; i <= 1; i++) {
                        for (int j = -1; j <= 1; j++) {
                            sum += values[cell(column + i, row + j)] * (2 - Math.abs(i)) * (2 - Math.abs(j));
                        }
                    }

                    result[row * WIDTH + column] = sum / 16;
                }
            }

            values = result;
        }

        return values;
    }

    /** The height that leaves the wanted part of the planet dry. */
    private static double seaLevel(double[] height, double land) {
        double[] sorted = height.clone();
        Arrays.sort(sorted);
        return sorted[(int) ((1 - land) * (CELLS - 1))];
    }

    /** In cells, positive on land and negative in the sea. */
    private static double[] distanceToCoast(boolean[] land) {
        double[] distance = new double[CELLS];
        Arrays.fill(distance, 1e6);

        for (int cell = 0; cell < CELLS; cell++) {
            int column = cell % WIDTH;
            int row = cell / WIDTH;

            if (land[cell(column + 1, row)] != land[cell] || land[cell(column - 1, row)] != land[cell]
                    || land[cell(column, row + 1)] != land[cell] || land[cell(column, row - 1)] != land[cell]) {
                distance[cell] = 0.5;
            }
        }

        // Twice around, because the map has no left and right end.
        for (int pass = 0; pass < 4; pass++) {
            int way = pass % 2 == 0 ? 1 : -1;

            for (int i = 0; i < CELLS; i++) {
                int cell = way > 0 ? i : CELLS - 1 - i;
                int column = cell % WIDTH;
                int row = cell / WIDTH;
                double best = distance[cell];
                best = Math.min(best, distance[cell(column - way, row)] + 1);
                best = Math.min(best, distance[cell(column, row - way)] + 1);
                best = Math.min(best, distance[cell(column - way, row - way)] + 1.414);
                best = Math.min(best, distance[cell(column + way, row - way)] + 1.414);
                distance[cell] = best;
            }
        }

        for (int cell = 0; cell < CELLS; cell++) {
            distance[cell] = (land[cell] ? 1 : -1) * Math.min(60, distance[cell]);
        }

        return distance;
    }

    /** The climate has cells that are twice as wide. */
    private static Climate climate(boolean[] land, double[] height) {
        boolean[] coarseLand = new boolean[Climate.CELLS];
        double[] coarseHeight = new double[Climate.CELLS];

        for (int cell = 0; cell < Climate.CELLS; cell++) {
            int column = cell % Climate.WIDTH * 2;
            int row = cell / Climate.WIDTH * 2;
            int dry = 0;

            for (int i = 0; i < 4; i++) {
                int part = cell(column + (i & 1), row + (i >> 1));
                dry += land[part] ? 1 : 0;
                coarseHeight[cell] += Math.max(0, height[part]) / 4;
            }

            coarseLand[cell] = dry >= 2;
        }

        return new Climate(coarseLand, coarseHeight);
    }

    private static double[] wide(double[] coarse) {
        double[] result = new double[CELLS];

        for (int cell = 0; cell < CELLS; cell++) {
            result[cell] = coarse[cell / WIDTH / 2 * Climate.WIDTH + cell % WIDTH / 2];
        }

        return blurred(result, 2);
    }

    private void store(int map, double[] values) {
        store(map, values, 1);
    }

    private void store(int map, double[] values, double factor) {
        for (int cell = 0; cell < CELLS; cell++) {
            maps[cell * MAPS + map] = (float) (values[cell] * factor);
        }
    }

    /** Green land with a mild climate, at one of the great rivers, and with mountains in sight. */
    private int findStart() {
        int best = 0;
        double most = -1e9;

        for (int cell = 0; cell < CELLS; cell++) {
            int column = cell % WIDTH;
            int row = cell / WIDTH;
            Place place = read(column, row);

            if (place.coast < 3 || place.mountains > 0.3) {
                continue;
            }

            double near = 0;

            for (int i = 0; i < 8; i++) {
                int way = i < 4 ? 7 : 11;
                near = Math.max(near, maps[cell(column + (i % 2 == 0 ? way : -way) * (i / 2 % 2), row
                        + (i % 2 == 0 ? way : -way) * (1 - i / 2 % 2)) * MAPS + MOUNTAINS]);
            }

            double river = 0;

            for (int j = -5; j <= 5; j++) {
                for (int i = -5; i <= 5; i++) {
                    // Next to it, not in it.
                    if (i * i + j * j > 3) {
                        river = Math.max(river, rivers.shownAt(cell(column + i, row + j)));
                    }
                }
            }

            double score = 3.2 * Math.min(1, Math.sqrt(river / 500)) - Math.abs(place.temperature - 12) / 5 - Math.abs(clamp(place.wetness(), 0, 3) - 1.7) * 1.5
                    - Math.abs(place.coast - 9) / 14 + Math.min(0.6, near) * 2.5 - place.mountains * 3
                    - Math.abs(place.seasons - 18) / 25;

            if (score > most) {
                most = score;
                best = cell;
            }
        }

        return best;
    }

    /** @param x cells to the east of the middle of the world, and z cells to the south */
    public Place at(double x, double z) {
        return read(x + startColumn, z + startRow);
    }

    private Place read(double x, double z) {
        int column = Noise.floor(x);
        int row = Noise.floor(z);
        double partX = x - column;
        double partZ = z - row;
        double[] sums = new double[MAPS];

        for (int j = -1; j <= 2; j++) {
            double shareZ = share(j - partZ);

            for (int i = -1; i <= 2; i++) {
                double share = share(i - partX) * shareZ;
                int start = wrapped(column + i, row + j) * MAPS;

                for (int map = 0; map < MAPS; map++) {
                    sums[map] += share * maps[start + map];
                }
            }
        }

        Place place = new Place();
        place.coast = sums[COAST];
        place.mountains = sums[MOUNTAINS];
        place.oldMountains = sums[OLD_MOUNTAINS];
        place.volcanoes = sums[VOLCANOES];
        place.depth = sums[DEPTH];
        place.temperature = sums[TEMPERATURE];
        place.seasons = sums[SEASONS];
        place.summerRain = sums[SUMMER_RAIN];
        place.winterRain = sums[WINTER_RAIN];
        place.wind = sums[WIND];
        return place;
    }

    /** Worlds have no end, so behind a pole the planet starts again on its other side. */
    private static int wrapped(int column, int row) {
        int around = Math.floorMod(row, 2 * HEIGHT);

        if (around >= HEIGHT) {
            around = 2 * HEIGHT - 1 - around;
            column += WIDTH / 2;
        }

        return around * WIDTH + Math.floorMod(column, WIDTH);
    }

    /** The weight of a cell at some distance. Such a curve has no corners. */
    private static double share(double distance) {
        double far = Math.abs(distance);
        return far < 1 ? (4 - 6 * far * far + 3 * far * far * far) / 6 : far < 2 ? (2 - far) * (2 - far) * (2 - far) / 6 : 0;
    }

    /**
     * The nearest river. Fills in the distance to its middle in cells at 0, and how large it is at 1, where 1 is a river that has
     * collected the water of a usual area.
     */
    public void river(double x, double z, double spacing, double usual, double[] result) {
        double column = x + startColumn;
        double row = z + startRow;
        double around = row - Math.floor(row / (2 * HEIGHT)) * 2 * HEIGHT;

        if (around >= HEIGHT) {
            around = Math.max(0, 2 * HEIGHT - 1 - around);
            column += WIDTH / 2.0;
        }

        column -= Math.floor(column / WIDTH) * WIDTH;
        rivers.nearest(column, around, spacing, usual, result);
    }

    /** Degrees north of the equator. */
    public double latitude(double z) {
        double around = Math.floorMod((long) Math.floor(z + startRow), 2L * HEIGHT);
        double row = around < HEIGHT ? around : 2 * HEIGHT - 1 - around;
        return StrictMath.toDegrees(StrictMath.asin(1 - 2 * (row + 0.5) / HEIGHT));
    }

    /** For checking the planet: whole maps, starting at the north pole. */
    public Place cellAt(int column, int row) {
        return read(column, row);
    }

    Drainage drainage() {
        return rivers;
    }

    public int plateAt(int column, int row) {
        return plates[row * WIDTH + column];
    }
}
