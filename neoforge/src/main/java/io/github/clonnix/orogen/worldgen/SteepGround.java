package io.github.clonnix.orogen.worldgen;

import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.clonnix.orogen.terrain.Setting;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * True where the ground is too steep for soil. New worlds use {@link RockSurface}, but this is saved in worlds from before
 * version 0.5.
 */
public record SteepGround(TerrainSettings settings) implements SurfaceRules.ConditionSource {
    public static final KeyDispatchDataCodec<SteepGround> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.<SteepGround>mapCodec(instance -> instance.group(
                    SettingsCodec.CODEC.optionalFieldOf("settings", TerrainSettings.DEFAULT).forGetter(SteepGround::settings)
            ).apply(instance, SteepGround::new)));

    @Override
    public SurfaceRules.Condition apply(SurfaceRules.Context context) {
        double amount = settings.get(Setting.BARE_ROCK);

        if (amount == 0) {
            return () -> false;
        }

        Terrain terrain = Terrains.of(context.randomState.getOrCreateNoise(Terrains.SEED_NOISE), settings);
        return new Condition(context, terrain, 2.1 - 1.5 * amount);
    }

    @Override
    public KeyDispatchDataCodec<? extends SurfaceRules.ConditionSource> codec() {
        return CODEC;
    }

    /** Belongs to one chunk, so only one thread uses it. */
    private static final class Condition implements SurfaceRules.Condition {
        private final SurfaceRules.Context context;
        private final Terrain terrain;
        private final double limit;
        private int x = Integer.MIN_VALUE;
        private int z;
        private boolean steep;

        Condition(SurfaceRules.Context context, Terrain terrain, double limit) {
            this.context = context;
            this.terrain = terrain;
            this.limit = limit;
        }

        @Override
        public boolean test() {
            if (x != context.blockX || z != context.blockZ) {
                x = context.blockX;
                z = context.blockZ;
                steep = terrain.steepness(x, z) > limit;
            }

            return steep || this.isOnRock();
        }

        /** The sides of arches and spikes are bare, but there can be grass in the middle of their tops. */
        private boolean isOnRock() {
            int y = context.blockY;

            if (terrain.rock(x, y, z) <= 0) {
                return false;
            }

            return terrain.rock(x + 6, y, z) <= 0 || terrain.rock(x - 6, y, z) <= 0 || terrain.rock(x, y, z + 6) <= 0
                    || terrain.rock(x, y, z - 6) <= 0;
        }
    }
}
