package io.github.clonnix.orogen.terrain;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Lets rivers shape the land. Rain is collected from every place down to the nearest large river or sea, and the more water
 * comes together, the flatter the valley becomes. That is the rule that real valleys follow.
 *
 * <p>The world is endless, so it is done in square tiles that overlap. Large rivers are at the height of the sea, and nothing
 * beyond them changes how water flows on this side. Tiles therefore agree almost everywhere, and where they do not, they are
 * blended.
 */
final class Landscape {
    /** The land without water. Has to give the same answer for the same place, whichever tile asks. */
    interface Land {
        /** Fills in the height above the sea at 0, whether water ends here at 1, how high it may rise at 2, and hardness at 3. */
        void at(double x, double z, double[] result);
    }

    /** Blocks between two simulated places. */
    static final int CELL = 16;

    /** Cells of a tile that no other tile has. */
    private static final int CORE = 128;
    /** Cells on each side that are blended with the next tile. */
    private static final int BLEND = 16;
    /** Cells on each side that are thrown away, because water from outside of the tile is missing there. */
    private static final int MARGIN = 56;
    private static final int SIZE = CORE + 2 * (BLEND + MARGIN);
    private static final int KEPT = CORE + 2 * BLEND + 4;

    private static final double BEND = 20;
    private static final int ROUNDS = 14;
    private static final int REMEMBERED = 256;

    /** How much flatter it gets where more water collects. Between 0.4 and 0.5 in nearly all measured landscapes. */
    private static final double CONCAVITY = 0.45;

    private static final int[] STEP_X = {1, 1, 0, -1, -1, -1, 0, 1};
    private static final int[] STEP_Z = {0, 1, 1, 1, 0, -1, -1, -1};

    private final Land land;
    private final Noise noise;
    private final double steepest;

    private final Map<Long, CompletableFuture<float[]>> tiles = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, CompletableFuture<float[]>> eldest) {
            return size() > REMEMBERED && eldest.getValue().isDone();
        }
    };

    Landscape(Land land, Noise noise, double steepest) {
        this.land = land;
        this.noise = noise;
        this.steepest = steepest;
    }

    /** The height above the sea after water has shaped it. */
    double height(double x, double z) {
        // Water can only flow in eight directions between cells. Bending the result hides that.
        double bendX = noise.layered(x / 120, z / 120, 2, 0.4) * BEND;
        double bendZ = noise.layered(x / 120 + 41.3, z / 120 - 17.9, 2, 0.4) * BEND;
        double cellX = (x + bendX) / CELL;
        double cellZ = (z + bendZ) / CELL;
        int tileX = Math.floorDiv(Noise.floor(cellX), CORE);
        int tileZ = Math.floorDiv(Noise.floor(cellZ), CORE);
        double insideX = cellX - tileX * CORE;
        double insideZ = cellZ - tileZ * CORE;

        int nextX = insideX < BLEND ? -1 : insideX > CORE - BLEND ? 1 : 0;
        int nextZ = insideZ < BLEND ? -1 : insideZ > CORE - BLEND ? 1 : 0;
        double shareX = nextX == 0 ? 0 : share(nextX < 0 ? insideX : CORE - insideX);
        double shareZ = nextZ == 0 ? 0 : share(nextZ < 0 ? insideZ : CORE - insideZ);

        double height = (1 - shareX) * (1 - shareZ) * read(tileX, tileZ, cellX, cellZ);

        if (shareX > 0) {
            height += shareX * (1 - shareZ) * read(tileX + nextX, tileZ, cellX, cellZ);
        }

        if (shareZ > 0) {
            height += (1 - shareX) * shareZ * read(tileX, tileZ + nextZ, cellX, cellZ);
        }

        if (shareX > 0 && shareZ > 0) {
            height += shareX * shareZ * read(tileX + nextX, tileZ + nextZ, cellX, cellZ);
        }

        return height;
    }

    /** How much the neighbor counts: half on the border, and nothing at the end of the blended part. */
    private static double share(double distance) {
        return Noise.smoothstep(BLEND, -BLEND, distance);
    }

    /** What one tile says, with a smooth curve between its cells. */
    double read(int tileX, int tileZ, double cellX, double cellZ) {
        float[] tile = tile(tileX, tileZ);
        double x = cellX - tileX * CORE + BLEND + 2;
        double z = cellZ - tileZ * CORE + BLEND + 2;
        int wholeX = (int) Math.max(1, Math.min(KEPT - 3, x));
        int wholeZ = (int) Math.max(1, Math.min(KEPT - 3, z));
        double partX = x - wholeX;
        double partZ = z - wholeZ;
        double[] rows = new double[4];

        for (int i = 0; i < 4; i++) {
            int start = (wholeZ + i - 1) * KEPT + wholeX;
            rows[i] = curve(tile[start - 1], tile[start], tile[start + 1], tile[start + 2], partX);
        }

        return curve(rows[0], rows[1], rows[2], rows[3], partZ);
    }

    /** A curve that never swings past its points by much, unlike most others. It rounds the corners of the cells. */
    private static double curve(double a, double b, double c, double d, double t) {
        double u = 1 - t;
        return (u * u * u * a + (3 * t * t * t - 6 * t * t + 4) * b + (3 * u * u * u - 6 * u * u + 4) * c + t * t * t * d) / 6;
    }

    private float[] tile(int tileX, int tileZ) {
        long key = (long) tileX << 32 | tileZ & 0xFFFFFFFFL;
        CompletableFuture<float[]> tile;
        boolean mine = false;

        synchronized (tiles) {
            tile = tiles.get(key);

            if (tile == null) {
                tile = new CompletableFuture<>();
                tiles.put(key, tile);
                mine = true;
            }
        }

        // Only one thread simulates a tile. The others wait for it instead of doing the same work.
        if (mine) {
            try {
                tile.complete(simulate(tileX, tileZ));
            } catch (Throwable error) {
                synchronized (tiles) {
                    tiles.remove(key);
                }

                tile.completeExceptionally(error);
            }
        }

        return tile.join();
    }

    private float[] simulate(int tileX, int tileZ) {
        int cells = SIZE * SIZE;
        int startX = tileX * CORE - BLEND - MARGIN;
        int startZ = tileZ * CORE - BLEND - MARGIN;
        float[] wanted = new float[cells];
        float[] limit = new float[cells];
        float[] uneven = new float[cells];
        float[] hard = new float[cells];
        boolean[] outlet = new boolean[cells];
        double[] result = new double[4];

        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                int cell = z * SIZE + x;
                land.at((startX + x) * (double) CELL, (startZ + z) * (double) CELL, result);
                boolean edge = x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1;
                wanted[cell] = (float) (edge ? result[0] * 0.7 : result[0]);
                outlet[cell] = edge || result[1] > 0;
                limit[cell] = (float) result[2];
                // Rock is not equally hard everywhere. Without this, valleys would be straight lines.
                double rock = noise.layered((startX + x) / 5.3, (startZ + z) / 5.3, 2, 0.6);
                double grain = (noise.hash(startX + x, startZ + z) & 0xFFFF) / 65535.0 - 0.5;
                hard[cell] = (float) (result[3] * (1 + 0.3 * noise.layered((startX + x) / 41.0 + 7.7, (startZ + z) / 41.0, 2, 0.5)));
                // The average height has to stay, so this makes valleys in hard rock narrower and steeper than in soft rock.
                uneven[cell] = (float) Noise.clamp(0.5 + 0.5 * result[3] + 0.45 * rock + 0.45 * grain, 0.5, 1.6);
            }
        }

        float[] height = wanted.clone();
        float[] hardness = new float[cells];
        Arrays.fill(hardness, 0.6F);
        Flow flow = new Flow();
        float[] wantedAround = around(wanted);

        for (int round = 0; round < ROUNDS; round++) {
            flow.follow(height, outlet, uneven);
            float[] shaped = new float[cells];

            for (int i = 0; i < cells; i++) {
                int cell = flow.order[i];
                int down = flow.down[cell];

                if (down < 0) {
                    shaped[cell] = wanted[cell];
                    continue;
                }

                double slope = hardness[cell] * uneven[cell] * Math.pow(flow.water[cell], -CONCAVITY);
                // Mountains have gentle feet of loose stones, and steep tops of bare rock.
                double top = 0.72 + 1.0 * Noise.smoothstep(50, 300, shaped[down]);
                slope = Math.min(slope, steepest * top * hard[cell]);
                shaped[cell] = (float) Math.min(shaped[down] + slope * flow.distance[cell] * CELL,
                        Math.max(limit[cell], shaped[down] + 0.02));
            }

            // The land has to stay as high as it was meant to be, on average. Only its shape should change.
            float[] shapedAround = around(shaped);

            for (int cell = 0; cell < cells; cell++) {
                float ratio = (wantedAround[cell] + 1) / (shapedAround[cell] + 1);
                hardness[cell] = Math.max(0.004F, Math.min(12, hardness[cell] * Math.max(0.6F, Math.min(1.7F, ratio))));
            }

            // Changing everything at once would make rivers jump between two ways forever.
            float keep = round == ROUNDS - 1 ? 0 : 0.35F;

            for (int cell = 0; cell < cells; cell++) {
                height[cell] = shaped[cell] + (height[cell] - shaped[cell]) * keep;
            }
        }

        float[] kept = new float[KEPT * KEPT];

        for (int z = 0; z < KEPT; z++) {
            System.arraycopy(height, (z + MARGIN - 2) * SIZE + MARGIN - 2, kept, z * KEPT, KEPT);
        }

        return kept;
    }

    /** The average of a wide square around every cell. */
    private static float[] around(float[] values) {
        int reach = 14;
        float[] rows = new float[values.length];
        float[] result = new float[values.length];

        for (int pass = 0; pass < 2; pass++) {
            float[] from = pass == 0 ? values : rows;
            float[] to = pass == 0 ? rows : result;
            int step = pass == 0 ? 1 : SIZE;
            int lineStep = pass == 0 ? SIZE : 1;

            for (int line = 0; line < SIZE; line++) {
                double sum = 0;
                int count = 0;

                for (int i = 0; i < reach; i++) {
                    sum += from[line * lineStep + i * step];
                    count++;
                }

                for (int i = 0; i < SIZE; i++) {
                    if (i + reach < SIZE) {
                        sum += from[line * lineStep + (i + reach) * step];
                        count++;
                    }

                    if (i - reach - 1 >= 0) {
                        sum -= from[line * lineStep + (i - reach - 1) * step];
                        count--;
                    }

                    to[line * lineStep + i * step] = (float) (sum / count);
                }
            }
        }

        return result;
    }

    /** Where the water of every cell goes to. */
    private static final class Flow {
        final int[] order = new int[SIZE * SIZE];
        final int[] down = new int[SIZE * SIZE];
        final float[] distance = new float[SIZE * SIZE];
        final float[] water = new float[SIZE * SIZE];
        private final float[] filled = new float[SIZE * SIZE];
        private final boolean[] seen = new boolean[SIZE * SIZE];
        private final long[] heap = new long[SIZE * SIZE + 1];
        private int heapSize;

        void follow(float[] height, boolean[] outlet, float[] uneven) {
            Arrays.fill(seen, false);
            heapSize = 0;

            for (int cell = 0; cell < height.length; cell++) {
                if (outlet[cell]) {
                    seen[cell] = true;
                    down[cell] = -1;
                    filled[cell] = height[cell];
                    push(height[cell], cell);
                }
            }

            // Climbs up from the rivers, always at the lowest place first. Hollows fill up until they overflow, so all water
            // finds a way out.
            int count = 0;

            while (heapSize > 0) {
                int cell = pop();
                order[count++] = cell;
                int x = cell % SIZE;
                int z = cell / SIZE;

                for (int i = 0; i < 8; i++) {
                    int nextX = x + STEP_X[i];
                    int nextZ = z + STEP_Z[i];

                    if (nextX < 0 || nextZ < 0 || nextX >= SIZE || nextZ >= SIZE || seen[nextZ * SIZE + nextX]) {
                        continue;
                    }

                    int next = nextZ * SIZE + nextX;
                    seen[next] = true;
                    filled[next] = Math.max(height[next], filled[cell] + 0.001F);
                    push(filled[next], next);
                }
            }

            // Water takes the steepest way down.
            for (int i = 0; i < count; i++) {
                int cell = order[i];
                water[cell] = 1;

                if (outlet[cell]) {
                    continue;
                }

                int x = cell % SIZE;
                int z = cell / SIZE;
                float best = 0;

                for (int k = 0; k < 8; k++) {
                    int next = (z + STEP_Z[k]) * SIZE + x + STEP_X[k];
                    float length = (k & 1) == 0 ? 1 : 1.41421F;
                    float slope = (filled[cell] - filled[next]) / length * (1.3F - 0.3F * uneven[next]);

                    if (filled[next] < filled[cell] && slope > best) {
                        best = slope;
                        down[cell] = next;
                        distance[cell] = length;
                    }
                }
            }

            for (int i = count - 1; i >= 0; i--) {
                int cell = order[i];

                if (down[cell] >= 0) {
                    water[down[cell]] += water[cell];
                }
            }
        }

        /** Height and cell fit in one number, which sorts by height first. */
        private void push(float height, int cell) {
            long entry = (long) Float.floatToIntBits(height + 4096) << 32 | cell;
            int place = ++heapSize;

            while (place > 1 && heap[place >> 1] > entry) {
                heap[place] = heap[place >> 1];
                place >>= 1;
            }

            heap[place] = entry;
        }

        private int pop() {
            int cell = (int) heap[1];
            long last = heap[heapSize--];
            int place = 1;

            while (place * 2 <= heapSize) {
                int child = place * 2;

                if (child < heapSize && heap[child + 1] < heap[child]) {
                    child++;
                }

                if (heap[child] >= last) {
                    break;
                }

                heap[place] = heap[child];
                place = child;
            }

            heap[place] = last;
            return cell;
        }
    }
}
