package io.github.clonnix.orogen.update;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pretends to be GitHub on this computer. */
class UpdaterTest {
    private static final Version OLD = new Version(0, 3, 9);
    private static final Version NEW = new Version(0, 3, 10);

    @Test
    void versionsAreComparedAsNumbers() {
        assertTrue(NEW.compareTo(OLD) > 0, "10 is newer than 9");
        assertTrue(new Version(0, 4, 1).compareTo(NEW) > 0, "terrain counts more than the build");
        assertTrue(!new Version(0, 4, 1).hasSameTerrain(NEW), "other terrain");
        assertEquals(NEW, Version.ofFile(NEW.fileName()).orElseThrow());
        assertTrue(Version.ofFile("orogen-neoforge-0.3.10-mc1.21.4.jar").isEmpty(), "other game version");
        assertTrue(Version.ofFile("other-0.3.10.jar").isEmpty(), "other mod");
    }

    @Test
    void newVersionIsInstalledAndOldOneRemoved() throws Exception {
        byte[] jar = jar("orogen", NEW.toString());
        Path mods = folder();

        try (Server server = new Server(jar, sha256(jar))) {
            Updater.Release release = server.updater().findNewer(OLD).orElseThrow();
            Path file = server.updater().install(release, mods);
            assertEquals(NEW.fileName(), file.getFileName().toString());
            assertEquals(2, count(mods));
            assertTrue(server.updater().findNewer(NEW).isEmpty(), "nothing newer than the newest");
        }

        assertEquals(List.of(), Updater.removeOlder(NEW, mods));
        assertEquals(1, count(mods));
        assertTrue(Files.exists(mods.resolve(NEW.fileName())), "the new one stays");
    }

    @Test
    void wrongFilesAreRefused() throws Exception {
        byte[] good = jar("orogen", NEW.toString());
        refuses(good, sha256(new byte[1]));
        refuses(jar("another", NEW.toString()), null);
        refuses(jar("orogen", "0.3.8"), null);
        refuses("not a jar".getBytes(StandardCharsets.UTF_8), null);
    }

    @Test
    void filesFromOtherPlacesAreIgnored() throws Exception {
        byte[] jar = jar("orogen", NEW.toString());

        try (Server server = new Server(jar, sha256(jar))) {
            Updater strict = new Updater(server.address("/latest"), Updater.DOWNLOADS);
            assertTrue(strict.findNewer(OLD).isEmpty(), "not from the right repository");
        }
    }

    private static void refuses(byte[] jar, String sha256) throws Exception {
        Path mods = folder();
        boolean refused = false;

        try (Server server = new Server(jar, sha256 == null ? sha256(jar) : sha256)) {
            server.updater().install(server.updater().findNewer(OLD).orElseThrow(), mods);
        } catch (IOException expected) {
            refused = true;
        }

        assertTrue(refused, "has to be refused");
        assertEquals(1, count(mods));
    }

    private static Path folder() throws IOException {
        Path mods = Files.createTempDirectory("mods");
        Files.writeString(mods.resolve(OLD.fileName()), "old");
        return mods;
    }

    private static long count(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.count();
        }
    }

    private static byte[] jar(String id, String version) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ZipOutputStream jar = new ZipOutputStream(bytes)) {
            jar.putNextEntry(new ZipEntry("META-INF/neoforge.mods.toml"));
            jar.write(("modId = \"" + id + "\"\nversion = \"" + version + "\"\n").getBytes(StandardCharsets.UTF_8));
        }

        return bytes.toByteArray();
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static final class Server implements AutoCloseable {
        private final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);

        Server(byte[] jar, String sha256) throws IOException {
            String file = address("/files/" + NEW.fileName()).toString();
            this.answer("/latest", ("{\"assets\": [{\"name\": \"notes.txt\", \"browser_download_url\": \"x\"}, {\"name\": \"" + NEW.fileName()
                    + "\", \"browser_download_url\": \"" + file + "\", \"digest\": \"sha256:" + sha256 + "\"}]}")
                    .getBytes(StandardCharsets.UTF_8));
            this.answer("/files/", jar);
            server.start();
        }

        private void answer(String path, byte[] content) {
            server.createContext(path, exchange -> {
                exchange.sendResponseHeaders(200, content.length);
                exchange.getResponseBody().write(content);
                exchange.close();
            });
        }

        URI address(String path) {
            return URI.create("http://localhost:" + server.getAddress().getPort() + path);
        }

        Updater updater() {
            return new Updater(address("/latest"), address("/files/").toString());
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
