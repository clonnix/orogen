package io.github.clonnix.orogen.planet;

/**
 * The surface of a ball, divided into nearly equal cells: the six sides of a cube, blown up. Unlike a map with latitudes, it has
 * no poles where cells get tiny.
 */
final class Sphere {
    /** Cells along one edge of a side. One cell is about 104 km wide on a planet as large as the earth. */
    static final int EDGE = 96;
    static final int CELLS = 6 * EDGE * EDGE;
    /** The angle between two cells next to each other, on average. */
    static final double STEP = StrictMath.PI / 2 / EDGE;
    static final double KILOMETERS = 6371 * STEP;

    static final double[] X = new double[CELLS];
    static final double[] Y = new double[CELLS];
    static final double[] Z = new double[CELLS];

    static {
        for (int side = 0; side < 6; side++) {
            for (int row = 0; row < EDGE; row++) {
                for (int column = 0; column < EDGE; column++) {
                    double a = StrictMath.tan(((column + 0.5) / EDGE - 0.5) * StrictMath.PI / 2);
                    double b = StrictMath.tan(((row + 0.5) / EDGE - 0.5) * StrictMath.PI / 2);
                    double length = Math.sqrt(1 + a * a + b * b);
                    double sign = side % 2 == 0 ? 1 : -1;
                    int cell = (side * EDGE + row) * EDGE + column;
                    int axis = side / 2;
                    X[cell] = (axis == 0 ? sign : a) / length;
                    Y[cell] = (axis == 0 ? a : axis == 1 ? sign : b) / length;
                    Z[cell] = (axis == 2 ? sign : b) / length;
                }
            }
        }
    }

    private Sphere() {
    }

    /** The cell in a direction, which does not have to have the length 1. */
    static int cell(double x, double y, double z) {
        double ax = Math.abs(x);
        double ay = Math.abs(y);
        double az = Math.abs(z);
        int side;
        double a;
        double b;

        if (ax >= ay && ax >= az) {
            side = x > 0 ? 0 : 1;
            a = y / ax;
            b = z / ax;
        } else if (ay >= az) {
            side = y > 0 ? 2 : 3;
            a = x / ay;
            b = z / ay;
        } else {
            side = z > 0 ? 4 : 5;
            a = x / az;
            b = y / az;
        }

        return (side * EDGE + place(b)) * EDGE + place(a);
    }

    private static int place(double slope) {
        return Math.min(EDGE - 1, (int) ((atan(slope) * (2 / Math.PI) + 0.5) * EDGE));
    }

    /** For slopes from -1 to 1, wrong by at most 0.0002, and much faster and the same on every computer. */
    private static double atan(double slope) {
        double size = Math.abs(slope);
        return slope * (Math.PI / 4 + (1 - size) * (0.2447 + 0.0663 * size));
    }
}
