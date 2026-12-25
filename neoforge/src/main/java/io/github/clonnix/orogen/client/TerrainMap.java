package io.github.clonnix.orogen.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.clonnix.orogen.Orogen;
import io.github.clonnix.orogen.terrain.MapPainter;
import io.github.clonnix.orogen.terrain.Terrain;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.OptionalInt;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/** The picture of the world on the settings screen. Painted in the background, so that sliders never stutter. */
final class TerrainMap implements AutoCloseable {
    private static final ResourceLocation TEXTURE = Orogen.id("terrain_map");
    static final int PIXELS = 256;

    private final DynamicTexture texture = new DynamicTexture(PIXELS, PIXELS, true);
    private CompletableFuture<MapPainter.Row[]> quick;
    private CompletableFuture<MapPainter.Row[]> exact;
    private MapPainter.Row[] shown;
    private volatile int newest;

    TerrainMap() {
        Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
    }

    /** Shows a quick picture first, and the exact one as soon as it is done. */
    void paint(Terrain terrain, double middleX, double middleZ, double blocksPerPixel) {
        int number = ++newest;
        quick = this.start(new MapPainter(terrain, middleX, middleZ, PIXELS, blocksPerPixel, false), number);
        exact = MapPainter.canBeExact(blocksPerPixel)
                ? quick.thenCompose(done ->
                        this.start(new MapPainter(terrain, middleX, middleZ, PIXELS, blocksPerPixel, true), number))
                : null;
    }

    private CompletableFuture<MapPainter.Row[]> start(MapPainter painter, int number) {
        return CompletableFuture.supplyAsync(() -> IntStream.range(0, PIXELS).parallel().mapToObj(row -> {
            // Nobody will see this one, because a slider was moved again.
            if (number != newest) {
                throw new CancellationException();
            }

            return painter.row(row);
        }).toArray(MapPainter.Row[]::new), Util.backgroundExecutor());
    }

    void draw(GuiGraphics graphics, int x, int y, int size) {
        if (quick != null && quick.isDone()) {
            this.show(quick);
            quick = null;
        }

        if (exact != null && exact.isDone()) {
            this.show(exact);
            exact = null;
        }

        graphics.blit(TEXTURE, x, y, size, size, 0, 0, PIXELS, PIXELS, PIXELS, PIXELS);
    }

    /** The height at a place on the map, from 0 to 1, or nothing while the first map is painted. */
    OptionalInt height(double x, double z) {
        if (shown == null) {
            return OptionalInt.empty();
        }

        int row = Math.min(PIXELS - 1, (int) (z * PIXELS));
        return OptionalInt.of((int) Math.floor(shown[row].heights()[Math.min(PIXELS - 1, (int) (x * PIXELS))]));
    }

    private void show(CompletableFuture<MapPainter.Row[]> painted) {
        if (painted.isCompletedExceptionally()) {
            return;
        }

        shown = painted.join();
        NativeImage image = texture.getPixels();

        for (int z = 0; z < PIXELS; z++) {
            for (int x = 0; x < PIXELS; x++) {
                int color = shown[z].colors()[x];
                // The image wants blue first.
                image.setPixelRGBA(x, z, 0xFF000000 | (color & 0xFF) << 16 | color & 0xFF00 | color >> 16 & 0xFF);
            }
        }

        texture.upload();
    }

    @Override
    public void close() {
        newest++;
        Minecraft.getInstance().getTextureManager().release(TEXTURE);
    }
}
