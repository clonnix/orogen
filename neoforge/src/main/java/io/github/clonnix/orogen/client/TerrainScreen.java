package io.github.clonnix.orogen.client;

import io.github.clonnix.orogen.terrain.Preset;
import io.github.clonnix.orogen.terrain.Setting;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import io.github.clonnix.orogen.worldgen.OrogenWorld;
import io.github.clonnix.orogen.worldgen.Terrains;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Categories on the left, their sliders in the middle, and a map of the real world on the right. */
final class TerrainScreen extends Screen {
    private static final int GAP = 4;
    private static final int TOP = 24;
    private static final double CLOSEST = 0.5;
    private static final double FARTHEST = 128;

    private final CreateWorldScreen parent;
    private TerrainSettings settings;
    private Setting.Category category = Setting.Category.CONTINENTS;
    private TerrainMap map;
    private Terrain terrain;
    private long seed;
    private double middleX;
    private double middleZ;
    private double blocksPerPixel = 24;
    private int mapX;
    private int mapSize;
    private boolean outdated = true;

    TerrainScreen(CreateWorldScreen parent) {
        super(Component.translatable("orogen.screen.title"));
        this.parent = parent;
        this.settings = OrogenWorld.settings(parent.getUiState().getSettings().selectedDimensions())
                .orElse(TerrainSettings.DEFAULT);
        this.seed = parent.getUiState().getSettings().options().seed();
    }

    @Override
    protected void init() {
        if (map == null) {
            map = new TerrainMap();
        }

        int bottom = height - 28;
        int categoryWidth = Math.min(90, width / 5);
        mapSize = Math.max(60, Math.min(bottom - TOP - 24, width * 2 / 5));
        mapX = width - mapSize - GAP;

        List<Setting.Category> categories = List.of(Setting.Category.values());
        int categoryHeight = Math.min(20, (bottom - TOP) / categories.size() - 2);

        for (int i = 0; i < categories.size(); i++) {
            Setting.Category shown = categories.get(i);
            Button button = Button.builder(Component.translatable("orogen.category." + shown.name().toLowerCase(Locale.ROOT)),
                    pressed -> {
                        category = shown;
                        this.rebuildWidgets();
                    }).bounds(GAP, TOP + i * (categoryHeight + 2), categoryWidth, categoryHeight).build();
            button.active = shown != category;
            this.addRenderableWidget(button);
        }

        this.addSliders(categoryWidth + 2 * GAP, mapX - categoryWidth - 3 * GAP, bottom);
        this.addMapButtons();
        this.addBottomButtons();
    }

    private void addSliders(int x, int sliderWidth, int bottom) {
        List<Setting> shown = new ArrayList<>();

        for (Setting setting : Setting.values()) {
            if (setting.category == category) {
                shown.add(setting);
            }
        }

        int sliderHeight = Math.min(20, (bottom - TOP) / shown.size() - 2);

        for (int i = 0; i < shown.size(); i++) {
            Setting setting = shown.get(i);
            this.addRenderableWidget(new SettingSlider(x, TOP + i * (sliderHeight + 2), sliderWidth, sliderHeight, setting,
                    settings.get(setting), value -> this.change(settings.with(setting, value))));
        }
    }

    private void addMapButtons() {
        int y = TOP + mapSize + 2;
        this.addRenderableWidget(Button.builder(Component.literal("-"), pressed -> this.zoom(2))
                .bounds(mapX, y, 20, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("+"), pressed -> this.zoom(0.5))
                .bounds(mapX + 22, y, 20, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("orogen.screen.new_seed"), pressed -> {
            parent.getUiState().setSeed(Long.toString(WorldOptions.randomSeed()));
            seed = parent.getUiState().getSettings().options().seed();
            this.change(settings);
        }).bounds(mapX + 44, y, mapSize - 44, 20).build());
    }

    private void addBottomButtons() {
        int buttonWidth = Math.min(150, (width - 4 * GAP) / 3);
        int x = (width - 3 * buttonWidth - 2 * GAP) / 2;
        int y = height - 24;
        Preset current = Preset.REALISTIC;

        for (Preset preset : Preset.values()) {
            if (preset.settings.equals(settings)) {
                current = preset;
            }
        }

        this.addRenderableWidget(CycleButton.<Preset>builder(preset -> Component.translatable("orogen.preset." + preset.id()))
                .withValues(Preset.values()).withInitialValue(current)
                .create(x, y, buttonWidth, 20, Component.translatable("orogen.screen.preset"), (button, preset) -> {
                    this.change(preset.settings);
                    this.rebuildWidgets();
                }));
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, pressed -> {
            parent.getUiState().updateDimensions(
                    (registries, dimensions) -> OrogenWorld.apply(registries, dimensions, settings));
            this.onClose();
        }).bounds(x + buttonWidth + GAP, y, buttonWidth, 20).build());
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, pressed -> this.onClose())
                .bounds(x + 2 * (buttonWidth + GAP), y, buttonWidth, 20).build());
    }

    private void change(TerrainSettings changed) {
        settings = changed;
        terrain = null;
        outdated = true;
    }

    private void zoom(double factor) {
        blocksPerPixel = Math.max(CLOSEST, Math.min(FARTHEST, blocksPerPixel * factor));
        outdated = true;
    }

    /** The same terrain as in the world that will be created with this seed. */
    private Terrain terrain() {
        if (terrain == null) {
            var noises = parent.getUiState().getSettings().worldgenLoadContext().lookupOrThrow(Registries.NOISE);
            var random = new XoroshiroRandomSource(seed).forkPositional();
            terrain = Terrains.of(Noises.instantiate(noises, random, Terrains.SEED_NOISE), settings);
        }

        return terrain;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);

        if (outdated) {
            outdated = false;
            map.paint(this.terrain(), middleX, middleZ, blocksPerPixel);
        }

        map.draw(graphics, mapX, TOP, mapSize);

        if (this.isOnMap(mouseX, mouseY)) {
            double scale = blocksPerPixel * TerrainMap.PIXELS / mapSize;
            int x = (int) Math.floor(middleX + (mouseX - mapX - mapSize / 2.0) * scale);
            int z = (int) Math.floor(middleZ + (mouseY - TOP - mapSize / 2.0) * scale);
            map.height((mouseX - mapX) / (double) mapSize, (mouseY - TOP) / (double) mapSize).ifPresent(y ->
                    graphics.renderTooltip(font, Component.translatable("orogen.screen.place", x, y, z), mouseX, mouseY));
        }
    }

    private boolean isOnMap(double x, double y) {
        return x >= mapX && x < mapX + mapSize && y >= TOP && y < TOP + mapSize;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double movedX, double movedY) {
        if (super.mouseDragged(x, y, button, movedX, movedY)) {
            return true;
        }

        if (!this.isOnMap(x, y)) {
            return false;
        }

        double scale = blocksPerPixel * TerrainMap.PIXELS / mapSize;
        middleX -= movedX * scale;
        middleZ -= movedY * scale;
        outdated = true;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrolledX, double scrolledY) {
        if (this.isOnMap(x, y) && scrolledY != 0) {
            this.zoom(scrolledY > 0 ? 0.5 : 2);
            return true;
        }

        return super.mouseScrolled(x, y, scrolledX, scrolledY);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        if (map != null) {
            map.close();
            map = null;
        }
    }
}
