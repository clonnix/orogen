package io.github.clonnix.orogen.worldgen;

import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.clonnix.orogen.terrain.Rocks;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

/** Layers of bare rock where the ground is too steep for soil, and loose stones below. Leaves everything else as it is. */
public record RockSurface(TerrainSettings settings) implements SurfaceRules.RuleSource {
    public static final KeyDispatchDataCodec<RockSurface> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.<RockSurface>mapCodec(instance -> instance.group(
                    SettingsCodec.CODEC.optionalFieldOf("settings", TerrainSettings.DEFAULT).forGetter(RockSurface::settings)
            ).apply(instance, RockSurface::new)));

    /** Cliffs are seen from the side, so rock goes deeper than soil. */
    private static final int CLIFF_DEPTH = 40;
    private static final int SCREE_DEPTH = 3;

    @Override
    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {
        return new Rule(Terrains.of(context.randomState.getOrCreateNoise(Terrains.SEED_NOISE), settings));
    }

    @Override
    public KeyDispatchDataCodec<? extends SurfaceRules.RuleSource> codec() {
        return CODEC;
    }

    /** Belongs to one chunk, so only one thread uses it. */
    private static final class Rule implements SurfaceRules.SurfaceRule {
        private final Terrain terrain;
        private final Rocks rocks;
        private int columnX = Integer.MIN_VALUE;
        private int columnZ;
        private double height;
        private boolean steep;
        private double scree;

        Rule(Terrain terrain) {
            this.terrain = terrain;
            this.rocks = terrain.rocks();
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            if (x != columnX || z != columnZ) {
                columnX = x;
                columnZ = z;
                height = terrain.block(x, z).height;
                steep = height > Terrain.SEA_LEVEL - 12 && terrain.steepness(x, z) > rocks.limit();
                scree = steep || height < Terrain.SEA_LEVEL ? 0 : rocks.scree(x, z);
            }

            // This is asked for every block down to the bottom of the world, and most of them are far below all of this.
            if (y < height - CLIFF_DEPTH) {
                return null;
            }

            if (steep || y > height - 1 && this.isLandmark(x, y, z)) {
                return MaterialBlocks.state(rocks.at(x, y, z));
            }

            if (scree > 0 && y > height - SCREE_DEPTH) {
                return MaterialBlocks.state(rocks.screeAt(x, z, scree));
            }

            return null;
        }

        /** Arches and spikes are bare, except for soil in the middle of tops that are wide enough. */
        private boolean isLandmark(int x, int y, int z) {
            if (terrain.rock(x, y, z) <= 0) {
                return false;
            }

            boolean top = terrain.rock(x, y + 4, z) <= 0;
            return !top || terrain.rock(x + 6, y, z) <= 0 || terrain.rock(x - 6, y, z) <= 0 || terrain.rock(x, y, z + 6) <= 0
                    || terrain.rock(x, y, z - 6) <= 0;
        }
    }
}
