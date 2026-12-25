package io.github.clonnix.orogen.planet;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.function.ToIntFunction;

/** Paints what the stages of a planet have made, to look at while changing them. */
public final class PlanetMaps {
    private static final int SEA = 0x1F3A5F;

    private PlanetMaps() {
    }

    /** Arguments: the folder, and optionally a seed. */
    public static void main(String[] arguments) throws IOException {
        File folder = new File(arguments[0]);
        long seed = arguments.length > 1 ? Long.parseLong(arguments[1]) : 1;
        Planet planet = new Planet(seed, 0.43);
        folder.mkdirs();
        save(planet, folder, "height", place -> place.coast > 0
                ? mix(place.mountains, 0x5F9A4A, 0xF4F4F4) : mix(place.depth / 8, 0x7FB8DC, 0x071A40));
        save(planet, folder, "volcanoes", place -> place.coast > 0 ? mix(place.volcanoes, 0xB0B0A0, 0xD02020) : SEA);
        save(planet, folder, "temperature", place -> mix((place.temperature + 20) / 50, 0x3050FF, 0xFF4010));
        save(planet, folder, "rain", place -> place.coast > 0
                ? mix((place.summerRain + place.winterRain) / 2500, 0xE8D8A0, 0x102090) : SEA);
        save(planet, folder, "climates", place -> place.coast > 0 ? place.koppen().color : SEA);

        BufferedImage plates = new BufferedImage(Planet.WIDTH, Planet.HEIGHT, BufferedImage.TYPE_INT_RGB);
        BufferedImage rivers = new BufferedImage(Planet.WIDTH, Planet.HEIGHT, BufferedImage.TYPE_INT_RGB);

        for (int row = 0; row < Planet.HEIGHT; row++) {
            for (int column = 0; column < Planet.WIDTH; column++) {
                plates.setRGB(column, row, java.awt.Color.HSBtoRGB(planet.plateAt(column, row) / 13F, 0.5F, 0.9F));
                double flow = planet.drainage().flow[row * Planet.WIDTH + column];
                rivers.setRGB(column, row, planet.cellAt(column, row).coast > 0
                        ? mix(Math.log(Math.max(1, flow)) / 6, 0xE8E0C8, 0x0040C0) : SEA);
            }
        }

        ImageIO.write(plates, "png", new File(folder, "plates.png"));
        ImageIO.write(rivers, "png", new File(folder, "rivers.png"));
    }

    private static void save(Planet planet, File folder, String name, ToIntFunction<Planet.Place> color) throws IOException {
        BufferedImage image = new BufferedImage(Planet.WIDTH, Planet.HEIGHT, BufferedImage.TYPE_INT_RGB);

        for (int row = 0; row < Planet.HEIGHT; row++) {
            for (int column = 0; column < Planet.WIDTH; column++) {
                image.setRGB(column, row, color.applyAsInt(planet.cellAt(column, row)));
            }
        }

        ImageIO.write(image, "png", new File(folder, name + ".png"));
    }

    private static int mix(double amount, int from, int to) {
        double part = Math.max(0, Math.min(1, amount));
        int color = 0;

        for (int shift = 16; shift >= 0; shift -= 8) {
            color |= (int) Math.round((from >> shift & 0xFF) * (1 - part) + (to >> shift & 0xFF) * part) << shift;
        }

        return color;
    }
}
