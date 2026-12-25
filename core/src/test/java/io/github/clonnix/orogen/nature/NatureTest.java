package io.github.clonnix.orogen.nature;

import io.github.clonnix.orogen.terrain.Setting;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NatureTest {
    /** Minecraft lets a chunk change the ones next to it, so nothing may reach farther than 16 blocks from its own chunk. */
    private static final int REACH = 16;

    /** Grass everywhere, as high as the terrain. */
    private static final class Meadow implements Scenery {
        final Map<String, Material> placed = new HashMap<>();
        private final Terrain terrain;
        private final int chunkX;
        private final int chunkZ;

        Meadow(Terrain terrain, int chunkX, int chunkZ) {
            this.terrain = terrain;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }

        @Override
        public int surface(int x, int z) {
            return (int) Math.ceil(terrain.block(x, z).height);
        }

        @Override
        public Soil soil(int x, int z) {
            return terrain.block(x, z).height > Terrain.SEA_LEVEL ? Soil.EARTH : Soil.NONE;
        }

        @Override
        public boolean isFree(int x, int y, int z) {
            return y >= this.surface(x, z) && !placed.containsKey(x + " " + y + " " + z);
        }

        @Override
        public boolean isFreeForWood(int x, int y, int z) {
            Material material = placed.get(x + " " + y + " " + z);
            return y >= this.surface(x, z) && (material == null || material.isLeaves());
        }

        @Override
        public boolean isLog(int x, int y, int z) {
            Material material = placed.get(x + " " + y + " " + z);
            return material != null && material.isLog();
        }

        @Override
        public boolean isWild(int x, int z) {
            return true;
        }

        @Override
        public void place(int x, int y, int z, Material material, int axis) {
            assertTrue(x >= chunkX * 16 - REACH && x < chunkX * 16 + 16 + REACH && z >= chunkZ * 16 - REACH
                    && z < chunkZ * 16 + 16 + REACH, () -> material + " too far from its chunk");
            placed.put(x + " " + y + " " + z, material);
        }

        @Override
        public void placeLeaves(int x, int y, int z, Material material, int distance) {
            assertTrue(distance >= 1 && distance <= 6, () -> "leaves would fall off at distance " + distance);
            this.place(x, y, z, material, 1);
        }
    }

    @Test
    void treesHoldTogether() {
        for (TreeKind kind : TreeKind.values()) {
            for (int i = 0; i < 60; i++) {
                Tree tree = new Tree(kind, i / 59.0, new SplittableRandom(i));
                assertTrue(!tree.logs().isEmpty(), () -> kind + " has no wood");
                assertTrue(kind == TreeKind.DEAD || !tree.leaves().isEmpty(), () -> kind + " has no leaves");

                for (Map.Entry<Tree.Place, Integer> leaf : tree.leaves().entrySet()) {
                    Tree.Place place = leaf.getKey();
                    int distance = leaf.getValue();
                    boolean held = false;

                    for (int[] way : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                        Tree.Place next = place.plus(way[0], way[1], way[2]);
                        held |= distance == 1 ? tree.logs().containsKey(next) : tree.leaves().getOrDefault(next, 9) == distance - 1;
                    }

                    assertTrue(held && distance <= 6, () -> kind + " has loose leaves");
                }
            }
        }
    }

    @Test
    void sameSeedGivesTheSameForest() {
        assertEquals(this.grow(TerrainSettings.DEFAULT), this.grow(TerrainSettings.DEFAULT));
    }

    @Test
    void forestDensityZeroGivesNoTrees() {
        Map<String, Material> bare = this.grow(TerrainSettings.DEFAULT.with(Setting.FOREST_DENSITY, 0)
                .with(Setting.FALLEN_WOOD, 0));
        assertTrue(bare.values().stream().noneMatch(material -> material.isLog() || material.isLeaves()), () -> "there are trees");
        assertTrue(this.grow(TerrainSettings.DEFAULT).values().stream().anyMatch(Material::isLog), () -> "there are no trees");
    }

    private Map<String, Material> grow(TerrainSettings settings) {
        Terrain terrain = new Terrain(3, settings);
        Nature nature = new Nature(terrain, 3, settings);
        Map<String, Material> all = new HashMap<>();

        for (int x = -60; x < 60; x += 6) {
            for (int z = -60; z < 60; z += 6) {
                Meadow meadow = new Meadow(terrain, x, z);
                nature.layBoulders(x, z, meadow);
                nature.plant(x, z, meadow);
                all.putAll(meadow.placed);
            }
        }

        return all;
    }
}
