package io.github.clonnix.orogen.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.data.worldgen.SurfaceRuleData;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.SurfaceRules;

/** Grass, sand, snow and so on, exactly like in a normal world. Saves copying Minecraft's long list into a file. */
public enum VanillaSurface implements SurfaceRules.RuleSource {
    INSTANCE;

    public static final KeyDispatchDataCodec<VanillaSurface> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(INSTANCE));

    private static final class Rules {
        static final SurfaceRules.RuleSource OVERWORLD = SurfaceRuleData.overworld();
    }

    @Override
    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {
        return Rules.OVERWORLD.apply(context);
    }

    @Override
    public KeyDispatchDataCodec<? extends SurfaceRules.RuleSource> codec() {
        return CODEC;
    }
}
