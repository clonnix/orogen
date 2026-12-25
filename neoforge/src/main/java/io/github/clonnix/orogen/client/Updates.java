package io.github.clonnix.orogen.client;

import com.mojang.logging.LogUtils;
import io.github.clonnix.orogen.Orogen;
import io.github.clonnix.orogen.update.Updater;
import io.github.clonnix.orogen.update.Version;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Keeps the mod up to date. New versions are used from the next start of the game on. Those that change the terrain are only
 * installed after asking, because new chunks would not fit to the old ones in worlds that already exist.
 */
final class Updates {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ModConfigSpec CONFIG;
    private static final ModConfigSpec.BooleanValue ENABLED;
    private static final ModConfigSpec.ConfigValue<String> SKIPPED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        ENABLED = builder.comment("Looks for a new version of Orogen on GitHub when the game starts.")
                .define("autoUpdate", true);
        SKIPPED = builder.comment("A version that changes the terrain, and that you did not want.").define("skippedVersion", "");
        CONFIG = builder.build();
    }

    private final Updater updater = new Updater();
    private final Path mods = FMLPaths.MODSDIR.get();
    /** Set in the background, and shown as soon as the main menu is open. */
    private volatile Updater.Release installed;
    private volatile Updater.Release question;

    private Updates() {
    }

    static void start(ModContainer container) {
        container.registerConfig(ModConfig.Type.STARTUP, CONFIG, Orogen.ID + ".toml");
        Path file = container.getModInfo().getOwningFile().getFile().getFilePath();
        Optional<Version> current = Version.read(container.getModInfo().getVersion().toString());
        Updates updates = new Updates();

        // Some launchers keep mods somewhere else, and a development version is not a file at all.
        if (!FMLEnvironment.production || current.isEmpty() || !updates.mods.equals(file.getParent()) || !ENABLED.get()) {
            return;
        }

        NeoForge.EVENT_BUS.addListener(updates::show);
        Thread.ofPlatform().daemon().name("Orogen update").start(() -> updates.look(current.get()));
    }

    private void look(Version current) {
        try {
            for (Path leftover : Updater.removeOlder(current, mods)) {
                LOGGER.info("{} is not used anymore, but could not be deleted yet", leftover.getFileName());
            }

            Optional<Updater.Release> newer = updater.findNewer(current);

            if (newer.isEmpty()) {
                return;
            }

            Updater.Release release = newer.get();

            if (release.version().hasSameTerrain(current)) {
                this.install(release);
            } else if (!release.version().toString().equals(SKIPPED.get())) {
                question = release;
            }
        } catch (Exception error) {
            // Playing without internet is fine.
            LOGGER.warn("Could not update Orogen: {}", error.toString());
        }
    }

    private void install(Updater.Release release) throws Exception {
        updater.install(release, mods);
        LOGGER.info("Orogen {} will be used from the next start on", release.version());
        installed = release;
    }

    private void show(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.getOverlay() != null || !(minecraft.screen instanceof TitleScreen menu)) {
            return;
        }

        if (installed != null) {
            SystemToast.add(minecraft.getToasts(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                    Component.translatable("orogen.update.title", installed.version().toString()),
                    Component.translatable("orogen.update.restart"));
            installed = null;
        }

        if (question != null) {
            Updater.Release release = question;
            question = null;
            minecraft.setScreen(new ConfirmScreen(wanted -> {
                minecraft.setScreen(menu);
                this.answer(release, wanted);
            }, Component.translatable("orogen.update.terrain", release.version().toString()),
                    Component.translatable("orogen.update.terrain.explanation"),
                    Component.translatable("orogen.update.terrain.yes"), Component.translatable("orogen.update.terrain.no")));
        }
    }

    private void answer(Updater.Release release, boolean wanted) {
        if (!wanted) {
            SKIPPED.set(release.version().toString());
            SKIPPED.save();
            return;
        }

        Thread.ofPlatform().daemon().name("Orogen update").start(() -> {
            try {
                this.install(release);
            } catch (Exception error) {
                LOGGER.warn("Could not update Orogen: {}", error.toString());
            }
        });
    }
}
