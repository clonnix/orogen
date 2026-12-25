package io.github.clonnix.orogen.terrain;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerrainTest {
    private static final int FAR = 30000;
    /** The simulation works in tiles of 2048 blocks, so tests with exact terrain stay close together. */
    private static final int NEAR = 3000;

    @Test
    void sameSeedGivesTheSameWorld() {
        Terrain first = new Terrain(5, TerrainSettings.DEFAULT);
        Terrain second = new Terrain(5, TerrainSettings.DEFAULT);

        for (int i = 0; i < 500; i++) {
            assertEquals(first.at(i * 97, i * -53).height, second.block(i * 97, i * -53).height);
        }
    }

    @Test
    void everySettingStaysInsideTheWorld() {
        for (Setting setting : Setting.values()) {
            for (double value : new double[] {setting.min, setting.max}) {
                TerrainSettings settings = TerrainSettings.DEFAULT.with(setting, value);
                Terrain terrain = new Terrain(9, settings);
                Random random = new Random(1);

                for (int i = 0; i < 1500; i++) {
                    double height = i % 2 == 0
                            ? terrain.roughly(random.nextInt(2 * FAR) - FAR, random.nextInt(2 * FAR) - FAR).height
                            : terrain.at(300 + random.nextInt(1400), 300 + random.nextInt(1400)).height;
                    assertTrue(height > WorldHeight.BOTTOM + 10 && height < settings.worldTop() - 30,
                            () -> setting + " at " + value + " gives height " + height);
                }
            }
        }
    }

    /** The game generates chunks in any order, and forgets tiles in between. */
    @Test
    void orderOfAskingDoesNotMatter() {
        Terrain forward = new Terrain(21, TerrainSettings.DEFAULT);
        Terrain backward = new Terrain(21, TerrainSettings.DEFAULT);
        double[] heights = new double[200];

        for (int i = 0; i < heights.length; i++) {
            heights[i] = forward.at(i * 41 - 4000, i * 17).height;
        }

        for (int i = heights.length - 1; i >= 0; i--) {
            assertEquals(heights[i], backward.at(i * 41 - 4000, i * 17).height);
        }
    }

    @Test
    void thereAreNoWallsBetweenTiles() {
        for (int seed = 0; seed < 3; seed++) {
            Terrain terrain = new Terrain(seed, TerrainSettings.DEFAULT);

            for (int z = 0; z < 2000; z += 8) {
                for (int x = 2048 - 300; x < 2048 + 300; x += 4) {
                    double step = Math.abs(terrain.block(x + 4, z).height - terrain.block(x, z).height);
                    // Cliffs at the sea are meant to be steep.
                    assertTrue(step < 24 || Math.abs(terrain.block(x, z).inland) < 0.03, "a step of " + step + " at " + x + ", " + z + " with seed " + seed);
                }
            }
        }
    }

    /** Streams Reflowing looks at the biome to know where water ends. */
    @Test
    void waterBiomesAreExactlyWhereWaterIs() {
        for (Preset preset : Preset.values()) {
            Terrain terrain = new Terrain(11, preset.settings);
            Random random = new Random(2);

            for (int i = 0; i < 5000; i++) {
                Ground ground = place(terrain, random);
                boolean ocean = ground.continentalness < -0.19;
                boolean river = Math.abs(ground.weirdness) < 0.05;
                assertEquals(ground.height < Terrain.SEA_LEVEL, ocean || river);
            }
        }
    }

    @Test
    void mostLandIsEasyToWalkOn() {
        Terrain terrain = new Terrain(3, TerrainSettings.DEFAULT);
        Random random = new Random(3);
        int land = 0;
        int easy = 0;

        for (int i = 0; i < 8000; i++) {
            int x = random.nextInt(2 * NEAR) - NEAR;
            int z = random.nextInt(2 * NEAR) - NEAR;

            if (terrain.block(x, z).height >= Terrain.SEA_LEVEL) {
                land++;
                easy += terrain.steepness(x, z) <= 1 ? 1 : 0;
            }
        }

        assertTrue(easy > land * 0.6, easy + " of " + land);
    }

    /** A hole in the ground of the sea or a river would show as a strange pit full of water. */
    @Test
    void cavernsStayAwayFromWater() {
        Terrain terrain = new Terrain(3, TerrainSettings.DEFAULT.with(Setting.GIANT_CAVERNS, 1).with(Setting.SEA_CAVES, 0));
        int holes = 0;

        for (int x = -2000; x < 2000; x += 9) {
            for (int z = -2000; z < 2000; z += 9) {
                Ground ground = terrain.block(x, z);

                for (int y = -50; y < ground.height; y += 7) {
                    if (terrain.hollow(x, y, z) > 0) {
                        holes++;
                        assertTrue(ground.height >= Terrain.SEA_LEVEL || y < ground.height - 6,
                                "a hole under water at " + x + ", " + y + ", " + z);
                    }
                }
            }
        }

        assertTrue(holes > 1000, "there have to be caverns, but only " + holes + " places are hollow");
    }

    @Test
    void landmarksCanBeTurnedOff() {
        TerrainSettings settings = TerrainSettings.DEFAULT;

        for (Setting setting : Setting.values()) {
            if (setting.category == Setting.Category.LANDMARKS) {
                settings = settings.with(setting, 0);
            }
        }

        Terrain with = new Terrain(3, TerrainSettings.DEFAULT);
        Terrain without = new Terrain(3, settings);
        int rocks = 0;

        for (int x = -2000; x < 2000; x += 9) {
            for (int z = -2000; z < 2000; z += 9) {
                rocks += with.rock(x, 75, z) > 0 ? 1 : 0;
                assertTrue(without.rock(x, 75, z) <= 0 && without.hollow(x, 20, z) <= 0, "nothing at " + x + ", " + z);
            }
        }

        assertTrue(rocks > 50, "there have to be rocks in the sea");
    }

    @Test
    void everyWorldHasAGoodStart() {
        for (Preset preset : Preset.values()) {
            for (int seed = 0; seed < 4; seed++) {
                Terrain terrain = new Terrain(seed, preset.settings);
                Terrain.Start start = terrain.starts().findFirst().orElseThrow();
                double height = terrain.block(start.x(), start.z()).height;
                assertTrue(height > Terrain.SEA_LEVEL && height <= Terrain.SEA_LEVEL + 40, preset + " starts at " + height);
            }
        }
    }

    /** Realistic must not mean unplayable: water is close, there is flat land, and no mountain range shuts anyone in. */
    @Test
    void startsAreFriendlyToSurvivalPlayers() {
        int step = 8;
        int size = 260;

        for (int seed = 0; seed < 5; seed++) {
            Terrain terrain = new Terrain(seed, TerrainSettings.DEFAULT);
            Terrain.Start start = terrain.starts().findFirst().orElseThrow();
            double[][] height = new double[size][size];
            double water = 1e9;
            int land = 0;

            for (int i = 0; i < size; i++) {
                for (int j = 0; j < size; j++) {
                    int x = (i - size / 2) * step;
                    int z = (j - size / 2) * step;
                    height[i][j] = terrain.block(start.x() + x, start.z() + z).height;
                    land += height[i][j] >= Terrain.SEA_LEVEL ? 1 : 0;
                    water = height[i][j] < Terrain.SEA_LEVEL ? Math.min(water, Math.hypot(x, z)) : water;
                }
            }

            assertTrue(water < 230, "the closest water is " + water + " blocks away with seed " + seed);
            boolean[][] seen = new boolean[size][size];
            ArrayDeque<int[]> next = new ArrayDeque<>();
            next.add(new int[] {size / 2, size / 2});
            seen[size / 2][size / 2] = true;
            int reached = 0;

            while (!next.isEmpty()) {
                int[] at = next.poll();
                reached += height[at[0]][at[1]] >= Terrain.SEA_LEVEL ? 1 : 0;

                for (int[] way : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int i = at[0] + way[0];
                    int j = at[1] + way[1];

                    if (i >= 0 && j >= 0 && i < size && j < size && !seen[i][j]
                            && Math.abs(height[i][j] - height[at[0]][at[1]]) <= step) {
                        seen[i][j] = true;
                        next.add(new int[] {i, j});
                    }
                }
            }

            int found = reached;
            assertTrue(reached > land * 0.95, "only " + found + " of " + land + " places can be reached with seed " + seed);
        }
    }

    @Test
    void settingsAreRoundedAndLimited() {
        TerrainSettings settings = TerrainSettings.DEFAULT.with(Setting.MOUNTAIN_HEIGHT, 1e9).with(Setting.ISLANDS, 0.7000001);
        assertEquals(1800, settings.get(Setting.MOUNTAIN_HEIGHT));
        assertEquals(0.7, settings.get(Setting.ISLANDS));
        assertEquals(TerrainSettings.DEFAULT, new TerrainSettings(TerrainSettings.DEFAULT.changed()));
    }

    private static Ground place(Terrain terrain, Random random) {
        return terrain.at(random.nextInt(2 * NEAR) - NEAR, random.nextInt(2 * NEAR) - NEAR);
    }
}
