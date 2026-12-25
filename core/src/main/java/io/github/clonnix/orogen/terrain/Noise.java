package io.github.clonnix.orogen.terrain;

/** Smooth random noise between about -1 and 1, which only depends on the position and the seed. */
public final class Noise {
    private static final int DIRECTIONS = 256;
    private static final double[] GRADIENT_X = new double[DIRECTIONS];
    private static final double[] GRADIENT_Z = new double[DIRECTIONS];

    static {
        for (int i = 0; i < DIRECTIONS; i++) {
            double angle = 2 * StrictMath.PI * i / DIRECTIONS;
            GRADIENT_X[i] = StrictMath.cos(angle);
            GRADIENT_Z[i] = StrictMath.sin(angle);
        }
    }

    private final int seed;
    private final double shiftX;
    private final double shiftZ;

    /**
     * This kind of noise is always 0 at the place 0, 0. Without moving it a bit for each seed, every world would have a river
     * and a mountain range at its spawn.
     */
    public Noise(long worldSeed, int salt) {
        this(worldSeed, salt, true);
    }

    public Noise(long worldSeed, int salt, boolean shifted) {
        long mixed = mix(worldSeed + salt * 0x9E3779B97F4A7C15L);
        this.seed = (int) (mixed ^ mixed >>> 32);
        this.shiftX = shifted ? (mixed >>> 44) / 1048576.0 : 0;
        this.shiftZ = shifted ? (mixed >>> 20 & 0xFFFFF) / 1048576.0 : 0;
    }

    public static long mix(long value) {
        value = (value ^ value >>> 30) * 0xBF58476D1CE4E5B9L;
        value = (value ^ value >>> 27) * 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }

    public static int hash(int seed, int x, int z) {
        int hash = seed ^ x * 0x27D4EB2D ^ z * 0x165667B1;
        hash = (hash ^ hash >>> 15) * 0x85EBCA6B;
        hash = (hash ^ hash >>> 13) * 0xC2B2AE35;
        return hash ^ hash >>> 16;
    }

    public int hash(int x, int z) {
        return hash(seed, x, z);
    }

    /** Several layers of noise, each half as wide and {@code gain} times as strong as the one before. */
    public double layered(double x, double z, int octaves, double gain) {
        double sum = 0;
        double strength = 1;
        double total = 0;
        x += shiftX;
        z += shiftZ;

        for (int i = 0; i < octaves; i++) {
            sum += octave(seed + i * 7919, x, z) * strength;
            total += strength;
            strength *= gain;

            // Turning each layer hides the grid that the noise is made on.
            double turnedX = 1.6 * x + 1.2 * z;
            z = -1.2 * x + 1.6 * z;
            x = turnedX;
        }

        return sum / total;
    }

    private static double octave(int seed, double x, double z) {
        int cellX = floor(x);
        int cellZ = floor(z);
        double dx = x - cellX;
        double dz = z - cellZ;
        double fadeX = dx * dx * dx * (dx * (dx * 6 - 15) + 10);
        double fadeZ = dz * dz * dz * (dz * (dz * 6 - 15) + 10);

        double north = lerp(fadeX, corner(seed, cellX, cellZ, dx, dz), corner(seed, cellX + 1, cellZ, dx - 1, dz));
        double south = lerp(fadeX, corner(seed, cellX, cellZ + 1, dx, dz - 1), corner(seed, cellX + 1, cellZ + 1, dx - 1, dz - 1));
        return lerp(fadeZ, north, south) * 1.41;
    }

    private static double corner(int seed, int cellX, int cellZ, double dx, double dz) {
        int direction = hash(seed, cellX, cellZ) & DIRECTIONS - 1;
        return GRADIENT_X[direction] * dx + GRADIENT_Z[direction] * dz;
    }

    /** The same kind of noise with a height as well, for rocks that hang over. */
    public double solid(double x, double y, double z) {
        int cellX = floor(x);
        int cellY = floor(y);
        int cellZ = floor(z);
        double dx = x - cellX;
        double dy = y - cellY;
        double dz = z - cellZ;
        double fadeX = dx * dx * (3 - 2 * dx);
        double fadeY = dy * dy * (3 - 2 * dy);
        double fadeZ = dz * dz * (3 - 2 * dz);
        double[] layers = new double[2];

        for (int i = 0; i < 2; i++) {
            double north = lerp(fadeX, corner(cellX, cellY + i, cellZ, dx, dy - i, dz),
                    corner(cellX + 1, cellY + i, cellZ, dx - 1, dy - i, dz));
            double south = lerp(fadeX, corner(cellX, cellY + i, cellZ + 1, dx, dy - i, dz - 1),
                    corner(cellX + 1, cellY + i, cellZ + 1, dx - 1, dy - i, dz - 1));
            layers[i] = lerp(fadeZ, north, south);
        }

        return lerp(fadeY, layers[0], layers[1]) * 1.5;
    }

    private double corner(int cellX, int cellY, int cellZ, double dx, double dy, double dz) {
        int hash = hash(seed + cellY * 0x2545F491, cellX, cellZ);
        double up = (hash >>> 8 & 0xFF) / 127.5 - 1;
        double flat = Math.sqrt(1 - Math.min(1, up * up));
        return (GRADIENT_X[hash & 0xFF] * dx + GRADIENT_Z[hash & 0xFF] * dz) * flat + up * dy;
    }

    public static int floor(double value) {
        int whole = (int) value;
        return value < whole ? whole - 1 : whole;
    }

    public static double lerp(double amount, double from, double to) {
        return from + amount * (to - from);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    /** Goes smoothly from 0 at {@code from} to 1 at {@code to}. */
    public static double smoothstep(double from, double to, double value) {
        double amount = clamp((value - from) / (to - from), 0, 1);
        return amount * amount * (3 - 2 * amount);
    }
}
