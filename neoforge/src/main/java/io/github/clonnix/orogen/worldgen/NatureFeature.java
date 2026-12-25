package io.github.clonnix.orogen.worldgen;

import io.github.clonnix.orogen.nature.Nature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Lets {@link Nature} fill one chunk. */
public final class NatureFeature extends Feature<NoneFeatureConfiguration> {
    public enum Kind { TREES, BOULDERS }

    private final Kind kind;

    public NatureFeature(Kind kind) {
        super(NoneFeatureConfiguration.CODEC);
        this.kind = kind;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        return OwnNature.of(context.level().getLevel(), context.chunkGenerator()).map(nature -> {
            LevelScenery scenery = new LevelScenery(context.level());
            int chunkX = context.origin().getX() >> 4;
            int chunkZ = context.origin().getZ() >> 4;

            if (kind == Kind.TREES) {
                nature.plant(chunkX, chunkZ, scenery);
            } else {
                nature.layBoulders(chunkX, chunkZ, scenery);
            }

            return true;
        }).orElse(false);
    }
}
