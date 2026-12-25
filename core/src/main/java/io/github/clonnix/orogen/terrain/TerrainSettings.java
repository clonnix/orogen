package io.github.clonnix.orogen.terrain;

import java.util.EnumMap;
import java.util.Map;

/** Everything that the player can change about the terrain. Two worlds with the same seed and settings are the same. */
public final class TerrainSettings {
    public static final TerrainSettings DEFAULT = new TerrainSettings(Map.of());

    private final EnumMap<Setting, Double> values = new EnumMap<>(Setting.class);

    public TerrainSettings(Map<Setting, Double> changed) {
        for (Setting setting : Setting.values()) {
            values.put(setting, setting.limit(changed.getOrDefault(setting, setting.standard)));
        }
    }

    public double get(Setting setting) {
        return values.get(setting);
    }

    public TerrainSettings with(Setting setting, double value) {
        Map<Setting, Double> changed = new EnumMap<>(values);
        changed.put(setting, value);
        return new TerrainSettings(changed);
    }

    /** Only the settings that are not the standard ones, so that saved worlds stay readable. */
    public Map<Setting, Double> changed() {
        Map<Setting, Double> changed = new EnumMap<>(values);
        changed.entrySet().removeIf(entry -> entry.getValue() == entry.getKey().standard);
        return changed;
    }

    /** The highest block that can be built on. */
    public int worldTop() {
        return WorldHeight.values()[(int) get(Setting.WORLD_HEIGHT)].top;
    }

    public WorldHeight worldHeight() {
        return WorldHeight.values()[(int) get(Setting.WORLD_HEIGHT)];
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TerrainSettings settings && values.equals(settings.values);
    }

    @Override
    public int hashCode() {
        // The hash of an enum constant differs between runs, but it is only used while the game runs.
        return values.hashCode();
    }
}
