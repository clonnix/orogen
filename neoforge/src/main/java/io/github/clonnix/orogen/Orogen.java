package io.github.clonnix.orogen;

import io.github.clonnix.orogen.worldgen.SteepGround;
import io.github.clonnix.orogen.worldgen.TerrainFunction;
import io.github.clonnix.orogen.worldgen.VanillaSurface;
import io.github.clonnix.orogen.worldgen.WorldStart;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(Orogen.ID)
public final class Orogen {
    public static final String ID = "orogen";

    public Orogen(IEventBus bus) {
        bus.addListener(Orogen::register);
        NeoForge.EVENT_BUS.addListener(WorldStart::choose);
    }

    private static void register(RegisterEvent event) {
        event.register(Registries.DENSITY_FUNCTION_TYPE, id("terrain"), () -> TerrainFunction.CODEC.codec());
        event.register(Registries.MATERIAL_CONDITION, id("steep_ground"), () -> SteepGround.CODEC.codec());
        event.register(Registries.MATERIAL_RULE, id("vanilla_surface"), () -> VanillaSurface.CODEC.codec());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
