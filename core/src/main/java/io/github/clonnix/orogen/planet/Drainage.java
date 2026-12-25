package io.github.clonnix.orogen.planet;

import io.github.clonnix.orogen.terrain.Noise;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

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
    /** Straight pieces per bend. */
    private static final int PIECES = 4;
    /** Millimeters per year that run off in an average cell. */
    private static final double USUAL_RUNOFF = 280;
    /** Smaller rivers than this are never needed, whatever the settings are. In cells of usual runoff. */
    private static final double SMALLEST = 5;

    /** Cells along one side of a block. */
    private static final int BLOCK = 4;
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

    /** All rivers in straight pieces: from x, from z, to x, to z, flow at the start and at the end. */
    private float[] pieces = new float[6 * 4096];
    private int count;
    /**
     * The pieces close to each block of cells. Those of block i are in {@link #close} from {@code starts[i]} to
     * {@code starts[i + 1]}. Every piece is only stored once, or a planet would need over a hundred megabytes.
     */
    private final int[] starts = new int[BLOCKS_WIDE * BLOCKS_HIGH + 1];
    private int[] close;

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
        draw(noise);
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

    private void draw(Noise noise) {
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
                lastX = x;
                lastZ = z;
            }
        }

        pieces = Arrays.copyOf(pieces, count * 6);
        sort();
    }

    /** Counts the pieces of every block first, so that all of them fit into one list. */
    private void sort() {
        int[] next = null;

        for (int pass = 0; pass < 2; pass++) {
            for (int piece = 0; piece < count; piece++) {
                int column = Noise.floor((pieces[piece * 6] + pieces[piece * 6 + 2]) / 2);
                int row = Noise.floor((pieces[piece * 6 + 1] + pieces[piece * 6 + 3]) / 2);
                int reach = (int) FARTHEST + 1;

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
        if (count * 6 == pieces.length) {
            pieces = Arrays.copyOf(pieces, pieces.length * 2);
        }

        int start = count++ * 6;
        pieces[start] = (float) x1;
        pieces[start + 1] = (float) z1;
        pieces[start + 2] = (float) x2;
        pieces[start + 3] = (float) z2;
        pieces[start + 4] = (float) flow1;
        pieces[start + 5] = (float) flow2;
    }

    /** @param spacing how many cells of usual runoff make a river */
    void nearest(double x, double z, double spacing, double[] result) {
        int column = Math.min(WIDTH - 1, Noise.floor(x));
        int row = Math.min(HEIGHT - 1, Noise.floor(z));
        int block = row / BLOCK * BLOCKS_WIDE + column / BLOCK;
        double best = FARTHEST;
        double size = 1;

        for (int index = starts[block]; index < starts[block + 1]; index++) {
            int i = close[index] * 6;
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
            double length = dx * dx + dz * dz;
            double part = length == 0 ? 0 : Noise.clamp(((x - startX) * dx + (z - startZ) * dz) / length, 0, 1);
            double water = Noise.lerp(part, pieces[i + 4], pieces[i + 5]) / spacing;

            if (water < 0.4) {
                continue;
            }

            double awayX = x - startX - part * dx;
            double awayZ = z - startZ - part * dz;
            double distance = Math.sqrt(awayX * awayX + awayZ * awayZ);

            // Smaller streams fade out instead of ending at once.
            if (water < 0.6) {
                distance += (0.6 - water) / 0.2 * FARTHEST;
            }

            if (distance < best) {
                best = distance;
                size = water;
            }
        }

        result[0] = best;
        result[1] = size;
    }
}
