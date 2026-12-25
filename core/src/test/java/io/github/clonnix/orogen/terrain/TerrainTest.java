package io.github.clonnix.orogen.terrain;

import org.junit.jupiter.api.Test;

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
                    assertTrue(step < 24, "a step of " + step + " at " + x + ", " + z + " with seed " + seed);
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

        assertTrue(easy > land * 0.65, easy + " of " + land);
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
