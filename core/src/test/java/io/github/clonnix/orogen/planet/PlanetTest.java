package io.github.clonnix.orogen.planet;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Looks for things that could not be on a real planet. The numbers of the earth are in docs/SCIENCE.md. */
class PlanetTest {
    private static final double LAND = 0.43;
    private static final int SEEDS = 6;

    @Test
    void sameSeedGivesTheSamePlanet() {
        Planet first = new Planet(4, LAND);
        Planet second = new Planet(4, LAND);

        for (int i = 0; i < 500; i++) {
            assertEquals(first.at(i * 0.77, i * 0.31).coast, second.at(i * 0.77, i * 0.31).coast);
            assertEquals(first.at(i * 0.77, i * 0.31).summerRain, second.at(i * 0.77, i * 0.31).summerRain);
        }
    }

    @Test
    void everyRiverReachesTheSeaAndOnlyGetsLarger() {
        for (int seed = 0; seed < SEEDS; seed++) {
            Drainage rivers = Planet.of(seed, LAND).drainage();

            for (int cell = 0; cell < rivers.down.length; cell++) {
                int at = cell;
                int steps = 0;

                while (rivers.down[at] >= 0) {
                    int next = rivers.down[at];
                    assertTrue(rivers.flow[next] >= rivers.flow[at] - 1e-9, () -> "a river loses water");
                    at = next;
                    assertTrue(++steps < 5000, () -> "a river runs in a circle");
                }

                int column = at % Planet.WIDTH;
                int row = at / Planet.WIDTH;
                assertTrue(Planet.of(seed, LAND).cellAt(column, row).coast < 0.6, () -> "a river ends on land");
            }
        }
    }

    /** On earth, nearly all high mountains are close to a place where plates meet or have met. */
    @Test
    void youngMountainsStandWherePlatesMeet() {
        int young = 0;
        int close = 0;

        for (int seed = 0; seed < SEEDS; seed++) {
            Planet planet = Planet.of(seed, LAND);

            for (int row = 20; row < Planet.HEIGHT - 20; row += 2) {
                for (int column = 0; column < Planet.WIDTH; column += 2) {
                    if (planet.cellAt(column, row).mountains > 0.45) {
                        young++;
                        close += hasBorder(planet, column, row) ? 1 : 0;
                    }
                }
            }
        }

        int found = close;
        int all = young;
        assertTrue(all > 200 && found > all * 0.9, () -> found + " of " + all + " mountains are at a border");
    }

    private static boolean hasBorder(Planet planet, int column, int row) {
        int plate = planet.plateAt(column, row);

        for (int i = -10; i <= 10; i++) {
            for (int j = -10; j <= 10; j++) {
                if (planet.plateAt(Math.floorMod(column + i, Planet.WIDTH), row + j) != plate) {
                    return true;
                }
            }
        }

        return false;
    }

    /** 14.2 % of the land on earth is hot desert, and 11.5 % is tropical savanna. */
    @Test
    void climatesAreAboutAsCommonAsOnEarth() {
        double[] land = new double[Koppen.values().length];
        double all = 0;

        for (int seed = 0; seed < SEEDS; seed++) {
            for (int row = 0; row < Planet.HEIGHT; row += 2) {
                for (int column = 0; column < Planet.WIDTH; column += 2) {
                    Planet.Place place = Planet.of(seed, LAND).cellAt(column, row);

                    if (place.coast > 0) {
                        land[place.koppen().ordinal()]++;
                        all++;
                    }
                }
            }
        }

        double hotDesert = land[Koppen.HOT_DESERT.ordinal()] / all;
        double savanna = land[Koppen.TROPICAL_SAVANNA.ordinal()] / all;
        assertTrue(hotDesert > 0.08 && hotDesert < 0.25, () -> "hot desert: " + hotDesert);
        assertTrue(savanna > 0.05 && savanna < 0.2, () -> "savanna: " + savanna);
        assertTrue(Arrays.stream(land).max().orElse(0) < 0.3 * all, () -> "one climate is nearly everywhere");
    }

    @Test
    void climateNeverChangesSuddenly() {
        Planet planet = Planet.of(2, LAND);

        // Also across the ends of the map, and over a pole.
        for (double x = -300; x < 400; x += 0.9) {
            for (double z = -300; z < 400; z += 7.3) {
                Planet.Place here = planet.at(x, z);
                Planet.Place next = planet.at(x + 0.25, z + 0.25);
                assertTrue(Math.abs(here.temperature - next.temperature) < 1.5, () -> "a jump in temperature");
                assertTrue(Math.abs(here.coast - next.coast) < 1, () -> "a jump at a coast");
            }
        }
    }

    @Test
    void itIsWarmAtTheEquatorAndDryBehindIt() {
        double warm = Climate.warmth(0);
        double cold = Climate.warmth(85);
        assertTrue(warm > 25 && cold < -15, () -> warm + " and " + cold);
        double wet = 0;
        double dry = 0;
        int wetCells = 0;
        int dryCells = 0;

        for (int seed = 0; seed < SEEDS; seed++) {
            Planet planet = Planet.of(seed, LAND);

            for (int row = 0; row < Planet.HEIGHT; row++) {
                double latitude = Math.abs(StrictMath.toDegrees(StrictMath.asin(1 - 2 * (row + 0.5) / Planet.HEIGHT)));

                for (int column = 0; column < Planet.WIDTH; column += 4) {
                    Planet.Place place = planet.cellAt(column, row);

                    if (latitude < 8) {
                        wet += place.summerRain + place.winterRain;
                        wetCells++;
                    } else if (latitude > 20 && latitude < 30) {
                        dry += place.summerRain + place.winterRain;
                        dryCells++;
                    }
                }
            }
        }

        double ratio = wet / wetCells / (dry / dryCells);
        assertTrue(ratio > 1.7, () -> "the equator only gets " + ratio + " times the rain of 25 degrees");
    }

    @Test
    void sphereCellsFindThemselves() {
        for (int cell = 0; cell < Sphere.CELLS; cell++) {
            assertEquals(cell, Sphere.cell(Sphere.X[cell], Sphere.Y[cell], Sphere.Z[cell]));
        }
    }
}
