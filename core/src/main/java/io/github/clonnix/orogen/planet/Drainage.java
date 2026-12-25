package io.github.clonnix.orogen.planet;

import io.github.clonnix.orogen.terrain.Noise;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;
import java.util.SplittableRandom;

/**
 * The large rivers of a planet. Rain that does not evaporate flows down to the sea, and where enough of it comes together, there
 * is a river. So rivers join on their way but never split or run in circles, and all of them reach the sea.
 */
public final class Drainage {
    /** Farther away than this, in cells, all distances to a river are the same. */
    public static final double FARTHEST = 5;

    private static final int WIDTH = Planet.WIDTH;
    private static final int HEIGHT = Planet.HEIGHT;
    private static final int CELLS = WIDTH * HEIGHT;
    /** Creeks change the land up to this many cells away. */
    private static final int CREEK_REACH = 2;
    /** Rivers this many cells farther away than the nearest one change nothing. */
    private static final double BLENDED = 1.3;
    /** Bank and size of the rivers around a place. Kept, because this is asked millions of times. */
    private static final ThreadLocal<double[]> CANDIDATES = ThreadLocal.withInitial(() -> new double[128]);
    /** How round hills between rivers are, in cells. */
    private static final double ROUNDING = 0.2;
    /** The size of the greatest rivers. */
    private static final double LARGEST = 4.2;
    /** Straight pieces per bend. */
    private static final int PIECES = 4;
    /** Millimeters per year that run off in an average cell. */
    private static final double USUAL_RUNOFF = 280;
    /** Smaller rivers than this are never needed, whatever the settings are. In cells of usual runoff. */
    private static final double SMALLEST = 5;

    /** Cells along one side of a block. */
    private static final int BLOCK = 2;
    private static final int BLOCKS_WIDE = WIDTH / BLOCK;
    private static final int BLOCKS_HIGH = HEIGHT / BLOCK;

    /** Where mountains begin, see {@link Planet.Place#mountains}. */
    private static final double HIGHEST_RIVER = 0.2;
    /** In cells. */
    private static final int SMALLEST_SEA = 60;

    /** The cell that water flows to, or -1 in the open sea. */
    final int[] down = new int[CELLS];
    /** All water that comes through, in cells of usual runoff. */
    final double[] flow = new double[CELLS];

    /** Like {@link #flow}, but only where a river can be seen. */
    private final double[] shown = new double[CELLS];

    /**
     * All rivers in straight pieces: from x, from z, to x, to z, flow at the start and at the end, and flow of the river that a
     * creek belongs to. The first two flows of a creek are below 0, and are its size instead.
     */
    private static final int NUMBERS = 7;
    private float[] pieces = new float[NUMBERS * 4096];
    private int count;
    private final boolean[] hasCreek = new boolean[CELLS];
    /**
     * The pieces close to each block of cells. Those of block i are in {@link #close} from {@code starts[i]} to
     * {@code starts[i + 1]}. Every piece is only stored once, or a planet would need over a hundred megabytes.
     */
    private final int[] starts = new int[BLOCKS_WIDE * BLOCKS_HIGH + 1];
    private int[] close;
    /** How far each entry of {@link #close} is from the middle of its block, at least. */
    private float[] nearness;

    private record Wet(double height, int cell) implements Comparable<Wet> {
        @Override
        public int compareTo(Wet other) {
            int result = Double.compare(height, other.height);
            // Without this, equal heights could come in another order on another computer.
            return result != 0 ? result : Integer.compare(cell, other.cell);
        }
    }

    Drainage(boolean[] dry, double[] height, double[] toCoast, double[] mountains, Climate climate, Noise noise) {
        boolean[] land = withoutPuddles(dry);
        double[] ground = new double[CELLS];

        for (int cell = 0; cell < CELLS; cell++) {
            int column = cell % WIDTH;
            int row = cell / WIDTH;
            // The sides of the map have to fit together, so the noise is mixed with itself there.
            double part = column / (double) WIDTH;
            double hills = (1 - part) * noise.layered(column / 9.0, row / 9.0, 4, 0.6)
                    + part * noise.layered((column - WIDTH) / 9.0, row / 9.0, 4, 0.6);
            ground[cell] = Math.min(1.5, height[cell]) + 12 * mountains[cell] + 0.9 * hills + 0.05 * Math.max(0, toCoast[cell]);
        }

        List<Integer> order = flood(land, ground);
        reachDeepWater(land, toCoast);

        for (int cell = 0; cell < CELLS; cell++) {
            flow[cell] = land[cell] ? runoff(climate, cell) / USUAL_RUNOFF : 0;
        }

        for (int i = order.size() - 1; i >= 0; i--) {
            int cell = order.get(i);

            if (land[cell] && down[cell] >= 0) {
                flow[down[cell]] += flow[cell];
            }
        }

        // The water of a mouth goes on until it is far from the coast, because the coast can still move by a few hundred blocks.
        for (int cell = 0; cell < CELLS; cell++) {
            if (land[cell] && down[cell] >= 0 && !land[down[cell]]) {
                double water = flow[cell];

                for (int at = down[cell]; at >= 0; at = down[at]) {
                    water = Math.max(water, flow[at]);
                    flow[at] = water;
                }
            }
        }

        grow(order, land, mountains);
        draw(noise, land, mountains);
    }

    /**
     * How large every river looks. On mountains, water lies too high for a river at the height of the sea, so rivers begin at
     * their feet. They also begin small, and get to their full size after a while.
     */
    private void grow(List<Integer> order, boolean[] land, double[] mountains) {
        double[] arriving = new double[CELLS];

        for (int i = order.size() - 1; i >= 0; i--) {
            int cell = order.get(i);

            if (!land[cell] || down[cell] < 0 || flow[cell] < SMALLEST) {
                continue;
            }

            boolean begins = arriving[cell] == 0;

            if (begins && mountains[cell] > HIGHEST_RIVER) {
                continue;
            }

            shown[cell] = Math.min(flow[cell], begins ? SMALLEST : 1.4 * arriving[cell] + 2);
            arriving[down[cell]] += shown[cell];
        }

        for (int cell = 0; cell < CELLS; cell++) {
            if (land[cell] && down[cell] >= 0 && !land[down[cell]] && shown[cell] > 0) {
                double water = shown[cell];

                for (int at = down[cell]; at >= 0; at = down[at]) {
                    water = Math.max(water, shown[at]);
                    shown[at] = water;
                }
            }
        }
    }

    /** Tiny seas inside of a continent overflow, so rivers must not end there. */
    private static boolean[] withoutPuddles(boolean[] dry) {
        boolean[] land = dry.clone();
        boolean[] seen = new boolean[CELLS];
        int[] found = new int[CELLS];

        for (int start = 0; start < CELLS; start++) {
            if (dry[start] || seen[start]) {
                continue;
            }

            int count = 1;
            found[0] = start;
            seen[start] = true;

            for (int next = 0; next < count; next++) {
                for (int i = 0; i < 9; i++) {
                    int other = neighbor(found[next], i);

                    if (other >= 0 && !dry[other] && !seen[other]) {
                        seen[other] = true;
                        found[count++] = other;
                    }
                }
            }

            for (int i = 0; count < SMALLEST_SEA && i < count; i++) {
                land[found[i]] = true;
            }
        }

        return land;
    }

    /** Climbs up from the sea, always at the lowest place first. Hollows fill up until they overflow. */
    private List<Integer> flood(boolean[] land, double[] ground) {
        List<Integer> order = new ArrayList<>(CELLS);
        PriorityQueue<Wet> next = new PriorityQueue<>();
        boolean[] seen = new boolean[CELLS];
        Arrays.fill(down, -1);

        for (int cell = 0; cell < CELLS; cell++) {
            if (!land[cell]) {
                seen[cell] = true;
                next.add(new Wet(0, cell));
            }
        }

        while (!next.isEmpty()) {
            Wet lowest = next.poll();
            order.add(lowest.cell);

            for (int i = 0; i < 9; i++) {
                int other = neighbor(lowest.cell, i);

                if (other >= 0 && !seen[other]) {
                    seen[other] = true;
                    down[other] = lowest.cell;
                    // Going diagonally is a longer way, so the slope is less.
                    double step = i % 2 == 0 ? 0.002 : 0.001;
                    next.add(new Wet(Math.max(ground[other], lowest.height + step), other));
                }
            }
        }

        return order;
    }

    /** One of the eight cells around, or -1. Rivers never need to cross a pole. */
    private static int neighbor(int cell, int number) {
        int row = cell / WIDTH + number / 3 - 1;

        if (number == 4 || row < 0 || row >= HEIGHT) {
            return -1;
        }

        return row * WIDTH + Math.floorMod(cell % WIDTH + number % 3 - 1, WIDTH);
    }

    private void reachDeepWater(boolean[] land, double[] toCoast) {
        for (int cell = 0; cell < CELLS; cell++) {
            if (land[cell] || toCoast[cell] < -5) {
                continue;
            }

            double farthest = toCoast[cell];

            for (int i = 0; i < 9; i++) {
                int other = neighbor(cell, i);

                if (other >= 0 && toCoast[other] < farthest) {
                    farthest = toCoast[other];
                    down[cell] = other;
                }
            }
        }
    }

    /** What is left of the rain after evaporation, in millimeters per year, by the curve of Budyko. */
    private static double runoff(Climate climate, int cell) {
        int coarse = cell / WIDTH / 2 * Climate.WIDTH + cell % WIDTH / 2;
        double rain = climate.summerRain[coarse] + climate.winterRain[coarse];

        if (rain < 1) {
            return 0;
        }

        // The curve wants to know how much could evaporate. Warm air can take up more.
        double possible = Math.max(150, 300 + 45 * climate.temperature[coarse]);
        double dry = possible / rain;
        double evaporates = Math.sqrt(dry * Math.tanh(1 / dry) * (1 - StrictMath.exp(-dry)));
        return rain * Math.max(0, 1 - evaporates);
    }

    private void draw(Noise noise, boolean[] land, double[] mountains) {
        boolean[] hasSource = new boolean[CELLS];

        for (int cell = 0; cell < CELLS; cell++) {
            if (down[cell] >= 0 && shown[cell] >= SMALLEST) {
                hasSource[down[cell]] = true;
            }
        }

        for (int cell = 0; cell < CELLS; cell++) {
            if (down[cell] < 0 || shown[cell] < SMALLEST) {
                continue;
            }

            int middle = down[cell];
            double[] from = point(noise, cell, cell);
            double[] bend = point(noise, middle, cell);

            if (!hasSource[cell]) {
                // A river starts here.
                add(from[0], from[1], (from[0] + bend[0]) / 2, (from[1] + bend[1]) / 2, shown[cell], shown[cell]);
            }

            if (down[middle] < 0) {
                add((from[0] + bend[0]) / 2, (from[1] + bend[1]) / 2, bend[0], bend[1], shown[cell], shown[cell]);
                continue;
            }

            // From halfway to this cell to halfway to the next one, around the cell. Joining rivers meet without a corner.
            double[] to = point(noise, down[middle], cell);
            double lastX = (from[0] + bend[0]) / 2;
            double lastZ = (from[1] + bend[1]) / 2;

            for (int i = 1; i <= PIECES; i++) {
                double part = i / (double) PIECES;
                double a = 0.5 * (1 - part) * (1 - part);
                double c = 0.5 * part * part;
                double b = 1 - a - c;
                double x = a * from[0] + b * bend[0] + c * to[0];
                double z = a * from[1] + b * bend[1] + c * to[1];
                double before = (i - 1.0) / PIECES;
                add(lastX, lastZ, x, z, Noise.lerp(before, shown[cell], shown[middle]), Noise.lerp(part, shown[cell], shown[middle]));

                if (i == PIECES / 2 && land[middle] && mountains[middle] < HIGHEST_RIVER) {
                    branch(noise.hash(cell % WIDTH + 7 * WIDTH, cell / WIDTH), x, z, x - lastX, z - lastZ, shown[middle], middle, land,
                            mountains);
                }

                lastX = x;
                lastZ = z;
            }
        }

        pieces = Arrays.copyOf(pieces, count * NUMBERS);
        sort();
    }

    /** Creeks join a river from both sides. They end before they reach other water, so that no water runs in a circle. */
    private void branch(int hash, double x, double z, double alongX, double alongZ, double river, int middle, boolean[] land,
                        double[] mountains) {
        SplittableRandom random = new SplittableRandom(hash);
        double length = Math.hypot(alongX, alongZ);

        if (length < 1e-6) {
            return;
        }

        for (int side = -1; side <= 1; side += 2) {
            if (random.nextDouble() > 0.72) {
                continue;
            }

            // Water joins at a sharp angle, coming from upstream.
            double angle = StrictMath.atan2(alongZ, alongX) + side * (2.1 - 0.7 * random.nextDouble());
            creek(random, x, z, angle, 4 + random.nextInt(6), 0.24 + 0.2 * random.nextDouble(), river, middle, land, mountains, true);
        }
    }

    private void creek(SplittableRandom random, double x, double z, double angle, int steps, double size, double river, int middle,
                       boolean[] land, double[] mountains, boolean canBranch) {
        double turn = 0;
        int own = middle;

        for (int i = 0; i < steps; i++) {
            turn = 0.5 * turn + 1.3 * (random.nextDouble() - 0.5);
            angle += turn;
            double step = 0.32 + 0.22 * random.nextDouble();
            double nextX = x + StrictMath.cos(angle) * step;
            double nextZ = z + StrictMath.sin(angle) * step;
            int row = Noise.floor(nextZ);

            if (row < 1 || row >= HEIGHT - 1) {
                return;
            }

            int cell = row * WIDTH + Math.floorMod(Noise.floor(nextX), WIDTH);

            if (cell != own && (!land[cell] || hasCreek[cell] || mountains[cell] > HIGHEST_RIVER
                    || i > 1 && shown[cell] >= SMALLEST)) {
                return;
            }

            hasCreek[cell] = true;
            own = cell;
            double before = size * (1 - 0.45 * i / steps);
            double after = size * (1 - 0.45 * (i + 1) / steps);
            add(x, z, nextX, nextZ, -before, -after, river);

            if (canBranch && i > 0 && random.nextDouble() < 0.4) {
                double way = angle + (random.nextDouble() < 0.5 ? -1 : 1) * (0.7 + 0.5 * random.nextDouble());
                creek(random, nextX, nextZ, way, 2 + random.nextInt(3), after * 0.8, river, own, land, mountains, false);
            }

            x = nextX;
            z = nextZ;
        }
    }

    /** Counts the pieces of every block first, so that all of them fit into one list. */
    private void sort() {
        int[] next = null;

        for (int pass = 0; pass < 2; pass++) {
            for (int piece = 0; piece < count; piece++) {
                int column = Noise.floor((pieces[piece * NUMBERS] + pieces[piece * NUMBERS + 2]) / 2);
                int row = Noise.floor((pieces[piece * NUMBERS + 1] + pieces[piece * NUMBERS + 3]) / 2);
                int reach = pieces[piece * NUMBERS + 4] < 0 ? CREEK_REACH + 1 : (int) FARTHEST + 1;

                for (int j = Math.floorDiv(row - reach, BLOCK); j <= Math.floorDiv(row + reach, BLOCK); j++) {
                    for (int i = Math.floorDiv(column - reach, BLOCK); i <= Math.floorDiv(column + reach, BLOCK); i++) {
                        if (j < 0 || j >= BLOCKS_HIGH) {
                            continue;
                        }

                        int block = j * BLOCKS_WIDE + Math.floorMod(i, BLOCKS_WIDE);

                        if (pass == 0) {
                            starts[block + 1]++;
                        } else {
                            close[next[block]++] = piece;
                        }
                    }
                }
            }

            if (pass == 0) {
                for (int block = 0; block < starts.length - 1; block++) {
                    starts[block + 1] += starts[block];
                }

                close = new int[starts[starts.length - 1]];
                next = starts.clone();
            }
        }

        nearness = new float[close.length];

        for (int block = 0; block < starts.length - 1; block++) {
            sortByNearness(block);
        }
    }

    /** The closest pieces come first, so that most of the others never have to be looked at. */
    private void sortByNearness(int block) {
        double middleX = (block % BLOCKS_WIDE + 0.5) * BLOCK;
        double middleZ = (block / BLOCKS_WIDE + 0.5) * BLOCK;
        int from = starts[block];
        long[] keys = new long[starts[block + 1] - from];

        for (int i = 0; i < keys.length; i++) {
            int piece = close[from + i] * NUMBERS;
            double x = (pieces[piece] + pieces[piece + 2]) / 2 - middleX;
            double z = (pieces[piece + 1] + pieces[piece + 3]) / 2 - middleZ;
            // Seen from the other end of the map.
            x -= WIDTH * Math.rint(x / WIDTH);
            double half = Math.hypot(pieces[piece + 2] - pieces[piece], pieces[piece + 3] - pieces[piece + 1]) / 2;
            float near = (float) Math.max(0, Math.sqrt(x * x + z * z) - half);
            keys[i] = (long) Float.floatToIntBits(near) << 32 | close[from + i];
        }

        Arrays.sort(keys);

        for (int i = 0; i < keys.length; i++) {
            close[from + i] = (int) keys[i];
            nearness[from + i] = Float.intBitsToFloat((int) (keys[i] >>> 32));
        }
    }

    /** Where the river goes through a cell. Not always the middle, or rivers would only run in eight directions. */
    private static double[] point(Noise noise, int cell, int close) {
        int hash = noise.hash(cell % WIDTH, cell / WIDTH);
        double x = cell % WIDTH + 0.7 * ((hash & 0xFFFF) / 65535.0 - 0.5);
        double z = cell / WIDTH + 0.7 * ((hash >>> 16) / 65535.0 - 0.5);

        // On the other end of the map.
        if (x - close % WIDTH > WIDTH / 2.0) {
            x -= WIDTH;
        } else if (close % WIDTH - x > WIDTH / 2.0) {
            x += WIDTH;
        }

        return new double[] {x, z};
    }

    private void add(double x1, double z1, double x2, double z2, double flow1, double flow2) {
        add(x1, z1, x2, z2, flow1, flow2, Math.max(flow1, flow2));
    }

    private void add(double x1, double z1, double x2, double z2, double flow1, double flow2, double river) {
        if (count * NUMBERS == pieces.length) {
            pieces = Arrays.copyOf(pieces, pieces.length * 2);
        }

        int start = count++ * NUMBERS;
        pieces[start] = (float) x1;
        pieces[start + 1] = (float) z1;
        pieces[start + 2] = (float) x2;
        pieces[start + 3] = (float) z2;
        pieces[start + 4] = (float) flow1;
        pieces[start + 5] = (float) flow2;
        pieces[start + 6] = (float) river;
    }

    double shownAt(int cell) {
        return shown[cell];
    }

    /** How wide a river is, compared to a usual one. Four times as much water makes it twice as wide. */
    private static double size(double water) {
        return Noise.clamp(0.75 * Math.sqrt(water), 0.22, LARGEST) * Noise.smoothstep(-0.2, 1.1, water);
    }

    /**
     * Fills in how far the river is at 0, and its size at 1. The nearest one is the one with the nearest bank, because the middle
     * of a wide river can be farther away than a creek next to it. Sizes go over into each other where two rivers meet.
     *
     * @param spacing how many cells of usual runoff make a river
     * @param usual cells from the middle to the bank of a river with the size 1
     */
    void nearest(double x, double z, double spacing, double usual, double[] result) {
        int column = Math.min(WIDTH - 1, Noise.floor(x));
        int row = Math.min(HEIGHT - 1, Noise.floor(z));
        int block = row / BLOCK * BLOCKS_WIDE + column / BLOCK;
        double best = FARTHEST;
        double[] banks = CANDIDATES.get();
        int found = 0;
        double fromMiddleX = x - (column / BLOCK + 0.5) * BLOCK;
        double fromMiddleZ = z - (row / BLOCK + 0.5) * BLOCK;
        // No bank can be closer than the middle of its river minus this.
        double reach = Math.sqrt(fromMiddleX * fromMiddleX + fromMiddleZ * fromMiddleZ) + LARGEST * usual;

        for (int index = starts[block]; index < starts[block + 1]; index++) {
            // Rivers that are this much farther away than the nearest one change nothing that could be seen.
            if (nearness[index] - reach > best + BLENDED) {
                break;
            }

            int i = close[index] * NUMBERS;
            double startX = pieces[i];

            // Seen from the other end of the map.
            if (startX - x > WIDTH / 2.0) {
                startX -= WIDTH;
            } else if (x - startX > WIDTH / 2.0) {
                startX += WIDTH;
            }

            double startZ = pieces[i + 1];
            double dx = pieces[i + 2] - pieces[i];
            double dz = pieces[i + 3] - pieces[i + 1];
            double fromX = x - startX;
            double fromZ = z - startZ;
            boolean creek = pieces[i + 4] < 0;
            double most = creek ? CREEK_REACH + 1 : FARTHEST + 1.6;

            if (Math.abs(fromX) > most + 1 || Math.abs(fromZ) > most + 1) {
                continue;
            }

            double river = pieces[i + 6] / spacing;

            if (river < (creek ? 0.9 : 0.4)) {
                continue;
            }

            double length = dx * dx + dz * dz;
            double part = length == 0 ? 0 : Noise.clamp((fromX * dx + fromZ * dz) / length, 0, 1);
            double water = Noise.lerp(part, pieces[i + 4], pieces[i + 5]);
            double awayX = fromX - part * dx;
            double awayZ = fromZ - part * dz;
            double distance = Math.sqrt(awayX * awayX + awayZ * awayZ);
            double size;

            if (creek) {
                size = -water;
                // Creeks only have small valleys.
                distance += Math.max(0, distance - 0.5) * 1.2;
                distance += Math.max(0, 1.3 - river) / 0.4 * FARTHEST;
            } else {
                water /= spacing;
                size = size(water);

                // Smaller rivers fade out instead of ending at once.
                if (water < 0.6) {
                    distance += (0.6 - water) / 0.2 * FARTHEST;
                }
            }

            double bank = distance - size * usual;

            if (bank >= FARTHEST || bank > best + BLENDED) {
                continue;
            }

            if (found * 2 == banks.length) {
                banks = Arrays.copyOf(banks, banks.length * 2);
                CANDIDATES.set(banks);
            }

            banks[found * 2] = bank;
            banks[found++ * 2 + 1] = size;
            best = Math.min(best, bank);
        }

        double sizes = 0;
        double weights = 0;
        double shared = 0;

        // Only now it is known which one is the nearest, so the order of the list cannot change the result.
        for (int i = 0; i < found; i++) {
            double bank = banks[i * 2];
            double left = 1 - (bank - best) / BLENDED;

            if (left <= 0) {
                continue;
            }

            double near = Math.max(0, bank + 0.25) + 0.03;
            double weight = left * left / (near * near * near * near);
            weight *= weight * (FARTHEST - bank);
            weights += weight;
            sizes += weight * banks[i * 2 + 1];
            shared += left * left * Math.exp(-bank / ROUNDING);
        }

        if (best > 0.08 && best < FARTHEST) {
            // Halfway between two rivers, the land would have a fold. This makes a round hill out of it.
            double round = Math.max(0.08, -ROUNDING * Math.log(shared));
            best += (Math.min(best, round) - best) * Noise.smoothstep(0.08, 0.7, best);
        }

        double size = weights == 0 ? 0.6 : sizes / weights;
        result[0] = best + size * usual;
        result[1] = size;
    }
}
