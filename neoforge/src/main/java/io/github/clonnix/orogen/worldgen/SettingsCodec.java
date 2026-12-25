package io.github.clonnix.orogen.worldgen;

import com.mojang.serialization.Codec;
import io.github.clonnix.orogen.terrain.Setting;
import io.github.clonnix.orogen.terrain.TerrainSettings;

import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/** Saves settings by name, and only the changed ones. Unknown names are skipped, so other versions can open the world. */
final class SettingsCodec {
    static final Codec<TerrainSettings> CODEC =
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).xmap(SettingsCodec::read, SettingsCodec::write);

    private SettingsCodec() {
    }

    private static TerrainSettings read(Map<String, Double> saved) {
        Map<Setting, Double> values = new EnumMap<>(Setting.class);

        for (Setting setting : Setting.values()) {
            Double value = saved.get(setting.id());

            if (value != null) {
                values.put(setting, value);
            }
        }

        return new TerrainSettings(values);
    }

    private static Map<String, Double> write(TerrainSettings settings) {
        Map<String, Double> saved = new TreeMap<>();
        settings.changed().forEach((setting, value) -> saved.put(setting.id(), value));
        return saved;
    }
}
