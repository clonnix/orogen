package io.github.clonnix.orogen.client;

import io.github.clonnix.orogen.terrain.Setting;
import io.github.clonnix.orogen.terrain.WorldHeight;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.DoubleConsumer;

final class SettingSlider extends AbstractSliderButton {
    private final Setting setting;
    private final DoubleConsumer changed;

    SettingSlider(int x, int y, int width, int height, Setting setting, double current, DoubleConsumer changed) {
        super(x, y, width, height, CommonComponents.EMPTY, (current - setting.min) / (setting.max - setting.min));
        this.setting = setting;
        this.changed = changed;
        this.setTooltip(Tooltip.create(Component.translatable("orogen.setting." + setting.id() + ".tooltip")));
        this.updateMessage();
    }

    private double chosen() {
        return setting.limit(setting.min + value * (setting.max - setting.min));
    }

    @Override
    protected void updateMessage() {
        this.setMessage(Component.translatable("options.generic_value",
                Component.translatable("orogen.setting." + setting.id()), describe(chosen())));
    }

    private Component describe(double number) {
        if (setting == Setting.WORLD_HEIGHT) {
            return Component.literal(Integer.toString(WorldHeight.values()[(int) number].top));
        }

        if (setting.step >= 1) {
            return Component.literal(Integer.toString((int) number));
        }

        return Component.literal(String.format(Locale.ROOT, "%.2f", number));
    }

    @Override
    protected void applyValue() {
        changed.accept(chosen());
    }
}
