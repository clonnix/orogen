package io.github.clonnix.orogen.planet;

import static io.github.clonnix.orogen.terrain.Noise.clamp;
import static io.github.clonnix.orogen.terrain.Noise.smoothstep;

/**
 * Warmth and rain for a whole planet. The sun warms it by latitude, three belts of wind on each side of the equator carry the
 * warmth and the water of the oceans over the land, and mountains take the rain out of the wind.
 *
 * <p>Calculated for July and January, so that places have seasons. docs/SCIENCE.md has the sources and the estimates.
 */
final class Climate {
    /** A map with latitudes. The first row is at the north pole. */
    static final int WIDTH = 256;
    static final int HEIGHT = 128;
    static final int CELLS = WIDTH * HEIGHT;

    /** Air carries 6.5 to 7.5 % more water for every degree, so it is dry where it is cold. */
    private static final double WATER_PER_DEGREE = 0.065;
    /** The mean of the whole earth, in millimeters per year. The amounts of the simulation are scaled to it. */
    private static final double MEAN_RAIN = 990;
    /** The belts of wind follow the sun by about this many degrees. */
    private static final double SEASON_SHIFT = 7;
    private static final int ROUNDS = 260;

    private static final double KILOMETERS_PER_CELL = 40000.0 / WIDTH;

    private final boolean[] land;
    private final double[] height;
    private final double[] coastPull = new double[CELLS];

    /** Mean of the year at the height of the sea, in degrees Celsius. */
    final double[] temperature = new double[CELLS];
    /** Difference between the warmest and the coldest half of the year, in degrees. */
    final double[] seasons = new double[CELLS];
    /** Millimeters in the summer half and in the winter half of the year. */
    final double[] summerRain = new double[CELLS];
    final double[] winterRain = new double[CELLS];
    /** The wind over the year, in meters per second, to the east and to the south. */
    final double[] windEast = new double[CELLS];
    final double[] windSouth = new double[CELLS];

    /** @param height kilometers above the sea */
    Climate(boolean[] land, double[] height) {
        this.land = land;
        this.height = new double[CELLS];

        for (int cell = 0; cell < CELLS; cell++) {
            // Air flows around and over wide, low land without losing much. Only mountains lift all of it.
            this.height[cell] = 0.2 * clamp(height[cell], 0, 1.2) + 0.6 * Math.max(0, height[cell] - 1.2);
        }
        double[] pull = new double[CELLS];

        for (int cell = 0; cell < CELLS; cell++) {
            pull[cell] = land[cell] ? 1 : 0;
        }

        for (int i = 0; i < 10; i++) {
            pull = blurred(pull);
        }

        System.arraycopy(pull, 0, coastPull, 0, CELLS);
        double[] warmth = currents();
        Season july = new Season(1, warmth);
        Season january = new Season(-1, warmth);
        double sum = 0;
        double area = 0;

        for (int cell = 0; cell < CELLS; cell++) {
            sum += july.rain[cell] + january.rain[cell];
            area++;
        }

        double scale = MEAN_RAIN / (sum / area);

        for (int cell = 0; cell < CELLS; cell++) {
            double latitude = latitude(cell / WIDTH);
            boolean north = latitude >= 0;
            double sea = 0.5 * (july.sea[cell] + january.sea[cell]);
            double near = 0.5 * (july.warmth[cell] + january.warmth[cell]);
            temperature[cell] = warmth(latitude) + near;
            // Land warms up and cools down much faster than water. The wind brings the calm climate of the sea to its coasts.
            seasons[cell] = 1 + (5 + 38 * (1 - sea)) * Math.pow(Math.abs(StrictMath.sin(StrictMath.toRadians(latitude))), 0.9);
            summerRain[cell] = scale * (north ? july : january).rain[cell];
            winterRain[cell] = scale * (north ? january : july).rain[cell];
            windEast[cell] = 0.5 * (july.east[cell] + january.east[cell]);
            windSouth[cell] = 0.5 * (july.south[cell] + january.south[cell]);
        }
    }

    static double latitude(int row) {
        return StrictMath.toDegrees(StrictMath.asin(1 - 2 * (row + 0.5) / HEIGHT));
    }

    /** How much narrower a cell is than on average. It is that much longer from north to south, so all have the same area. */
    private static double narrow(int row) {
        double height = 1 - 2 * (row + 0.5) / HEIGHT;
        return Math.max(0.12, Math.sqrt(1 - height * height)) / 0.8;
    }

    /** Mean of the year in degrees Celsius. A curve through the real means of the earth: 27 at the equator, -18 at the poles. */
    static double warmth(double latitude) {
        double sin = Math.abs(StrictMath.sin(StrictMath.toRadians(latitude)));
        return 27 - 45 * sin * sin * sin;
    }

    private static int cell(int column, int row) {
        // Over the pole is the other side of the planet.
        if (row < 0) {
            row = -1 - row;
            column += WIDTH / 2;
        } else if (row >= HEIGHT) {
            row = 2 * HEIGHT - 1 - row;
            column += WIDTH / 2;
        }

        return row * WIDTH + Math.floorMod(column, WIDTH);
    }

    private static double[] blurred(double[] values) {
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

        return result;
    }

    /**
     * Oceans turn in large circles. Along their western side, water from the equator flows towards the poles, and along the
     * eastern side cold water comes back. Closer to the poles it is the other way around, which keeps Norway free of ice.
     */
    private double[] currents() {
        double[] result = new double[CELLS];

        for (int row = 0; row < HEIGHT; row++) {
            double latitude = Math.abs(latitude(row));
            double warmCircle = smoothstep(5, 18, latitude) * smoothstep(48, 36, latitude);
            double coldCircle = smoothstep(42, 52, latitude) * smoothstep(80, 66, latitude);

            for (int column = 0; column < WIDTH; column++) {
                if (land[row * WIDTH + column]) {
                    continue;
                }

                int west = distance(column, row, -1);
                int east = distance(column, row, 1);

                // Water that goes all around the planet has no sides, like the sea around Antarctica.
                if (west + east >= WIDTH) {
                    continue;
                }

                double wide = smoothstep(6, 24, west + east);
                double westSide = StrictMath.exp(-west / 7.0);
                double eastSide = StrictMath.exp(-east / 9.0);
                result[row * WIDTH + column] =
                        wide * (warmCircle * (3 * westSide - 5 * eastSide) + coldCircle * (7 * eastSide - 4 * westSide));
            }
        }

        return blurred(result);
    }

    private int distance(int column, int row, int way) {
        for (int i = 1; i < WIDTH; i++) {
            if (land[cell(column + i * way, row)]) {
                return i;
            }
        }

        return WIDTH;
    }

    private final class Season {
        final double[] east = new double[CELLS];
        final double[] south = new double[CELLS];
        /** Rain, without a unit yet. */
        final double[] rain = new double[CELLS];
        /** How much of the air was over the sea not long ago, from 0 to 1. */
        final double[] sea = new double[CELLS];
        /** Degrees that the wind brings from warm or cold water. */
        final double[] warmth = new double[CELLS];

        /** @param sun 1 for July and -1 for January */
        Season(int sun, double[] currents) {
            for (int row = 0; row < HEIGHT; row++) {
                blow(row, sun);
            }

            carry(sun, currents);
        }

        private void blow(int row, int sun) {
            // Everything moves towards the side that has summer.
            double latitude = latitude(row) - sun * SEASON_SHIFT;
            double far = Math.abs(latitude);
            double side = latitude > 0 ? 1 : -1;
            double toEast;
            double toPole;

            if (far < 30) {
                double part = StrictMath.sin(StrictMath.PI * far / 30);
                toEast = -2.5 - 4 * part;
                toPole = -3 * part;
            } else if (far < 60) {
                double part = StrictMath.sin(StrictMath.PI * (far - 30) / 30);
                toEast = -2.5 * smoothstep(34, 30, far) + 8 * part;
                toPole = 1.8 * part;
            } else {
                double part = StrictMath.sin(StrictMath.PI * Math.min(1, (far - 60) / 30));
                toEast = -4 * part;
                toPole = -1.5 * part;
            }

            // Hot land in summer sucks in air from the sea, and cold land in winter blows it out. That is a monsoon.
            double real = latitude(row);
            double heat = 260 * sun * Math.signum(real) * smoothstep(3, 14, Math.abs(real)) * smoothstep(48, 32, Math.abs(real));

            for (int column = 0; column < WIDTH; column++) {
                int cell = row * WIDTH + column;
                double pullEast = coastPull[cell(column + 2, row)] - coastPull[cell(column - 2, row)];
                double pullSouth = coastPull[cell(column, row + 2)] - coastPull[cell(column, row - 2)];
                east[cell] = toEast + clamp(heat * pullEast / 4, -7, 7);
                south[cell] = -toPole * side + clamp(heat * pullSouth / 4, -7, 7);
            }
        }

        private void carry(int sun, double[] currents) {
            double[] water = new double[CELLS];
            double[] most = new double[CELLS];
            double[] belt = new double[CELLS];
            double[] climb = new double[CELLS];
            double[] storms = new double[CELLS];
            double[] way = new double[CELLS];
            double[] supply = new double[CELLS];
            int[][] from = new int[4][CELLS];
            double[][] share = new double[4][CELLS];

            for (int row = 0; row < HEIGHT; row++) {
                double real = latitude(row);
                double latitude = real - sun * SEASON_SHIFT;
                double far = Math.abs(latitude);
                // Air rises near the equator and where warm and cold air meet, and sinks in between, where it hardly ever rains.
                double rises = 0.2 * StrictMath.exp(-(far / 10) * (far / 10)) + 0.125 * StrictMath.exp(-Math.pow((far - 50) / 18, 2))
                        + 0.011;

                for (int column = 0; column < WIDTH; column++) {
                    int cell = row * WIDTH + column;
                    double season = sun * Math.signum(real) * (land[cell] ? 9 : 3) * Math.abs(StrictMath.sin(StrictMath.toRadians(real)));
                    double degrees = Climate.warmth(real) + currents[cell] + season - 6.5 * height[cell];
                    most[cell] = StrictMath.exp(WATER_PER_DEGREE * (degrees - 27));
                    belt[cell] = rises;
                    storms[cell] = 0.06 + 0.5 * smoothstep(24, 42, far) * smoothstep(85, 65, far);
                    double narrow = narrow(row);
                    double moveX = east[cell] / narrow;
                    double moveY = south[cell] * narrow;
                    double speed = Math.max(1, Math.hypot(moveX, moveY));
                    // One round moves the air by about one cell. Where cells are narrow, that is a shorter way.
                    double x = column - moveX / speed;
                    double y = row - moveY / speed;
                    // Fast wind brings more water in the same time.
                    supply[cell] = clamp(Math.hypot(east[cell], south[cell]), 3, 9);
                    way[cell] = Math.max(0.15, Math.hypot(east[cell], south[cell]) / speed);
                    double up = height[cell] - height[cell((int) Math.round(x), (int) Math.round(y))];
                    climb[cell] = Math.max(0, up);
                    int left = (int) Math.floor(x);
                    int top = (int) Math.floor(y);
                    double partX = x - left;
                    double partY = y - top;

                    for (int i = 0; i < 4; i++) {
                        from[i][cell] = cell(left + (i & 1), top + (i >> 1));
                        share[i][cell] = ((i & 1) == 0 ? 1 - partX : partX) * (i >> 1 == 0 ? 1 - partY : partY);
                    }
                }
            }

            double[] overLand = new double[CELLS];

            for (int cell = 0; cell < CELLS; cell++) {
                overLand[cell] = StrictMath.exp(-KILOMETERS_PER_CELL * way[cell] / 1500);
            }

            double[] sea = this.sea;
            double[] warmth = this.warmth;

            for (int round = 0; round < ROUNDS; round++) {
                double[] newWater = new double[CELLS];
                double[] newSea = new double[CELLS];
                double[] newWarmth = new double[CELLS];

                for (int cell = 0; cell < CELLS; cell++) {
                    double wet = 0;
                    double calm = 0;
                    double warm = 0;

                    for (int i = 0; i < 4; i++) {
                        wet += share[i][cell] * water[from[i][cell]];
                        calm += share[i][cell] * sea[from[i][cell]];
                        warm += share[i][cell] * warmth[from[i][cell]];
                    }

                    // Storms stir the air, and take water along in every direction.
                    int column = cell % WIDTH;
                    int row = cell / WIDTH;
                    double around = 0.25 * (water[cell(column + 3, row)] + water[cell(column - 3, row)]
                            + water[cell(column, row + 3)] + water[cell(column, row - 3)]);
                    wet += storms[cell] * (around - wet);

                    if (!land[cell]) {
                        wet += Math.max(0, 0.85 * most[cell] - wet) * 0.22 * way[cell];
                    }

                    double falls = wet * Math.min(0.75, belt[cell] * way[cell] + 0.45 * climb[cell]);
                    // What no longer fits into colder air falls as well.
                    falls += 0.25 * Math.max(0, wet - falls - most[cell]);
                    // Plants and wet ground give some of the rain back to the air.
                    newWater[cell] = wet - falls * (land[cell] ? 0.38 : 1);
                    rain[cell] = falls / way[cell] * supply[cell];
                    newSea[cell] = land[cell] ? calm * overLand[cell] : calm + (1 - calm) * 0.35;
                    newWarmth[cell] = land[cell] ? warm * overLand[cell] : warm + (currents[cell] - warm) * 0.4;
                }

                water = newWater;
                sea = newSea;
                warmth = newWarmth;
            }

            // Weather is never exactly the same, which spreads the rain out.
            double[] spread = blurred(rain);
            System.arraycopy(spread, 0, rain, 0, CELLS);
            System.arraycopy(sea, 0, this.sea, 0, CELLS);
            System.arraycopy(warmth, 0, this.warmth, 0, CELLS);
        }
    }
}
