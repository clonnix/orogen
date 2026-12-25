package io.github.clonnix.orogen.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Gets new versions from the releases on GitHub.
 *
 * <p>The file of a running mod cannot be replaced on Windows. So a new version is put next to it. NeoForge only loads the newest
 * version of a mod, and that one removes the old file with {@link #removeOlder}.
 */
public final class Updater {
    public static final URI RELEASES = URI.create("https://api.github.com/repos/clonnix/orogen/releases/latest");
    public static final String DOWNLOADS = "https://github.com/clonnix/orogen/releases/download/";

    private static final int LARGEST_FILE = 50_000_000;

    /** @param sha256 what the content of the file has to add up to, as GitHub calculated it */
    public record Release(Version version, URI file, String sha256) {
    }

    private final URI releases;
    private final String downloads;
    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public Updater() {
        this(RELEASES, DOWNLOADS);
    }

    /** Tests use another address. */
    Updater(URI releases, String downloads) {
        this.releases = releases;
        this.downloads = downloads;
    }

    /** The newest release, if it is newer than this one. */
    public Optional<Release> findNewer(Version current) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(releases)
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Orogen/" + current)
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        // There are no releases yet.
        if (response.statusCode() == 404) {
            return Optional.empty();
        }

        if (response.statusCode() != 200) {
            throw new IOException("GitHub answered with " + response.statusCode());
        }

        try {
            return read(JsonParser.parseString(response.body()).getAsJsonObject())
                    .filter(release -> release.version.compareTo(current) > 0);
        } catch (RuntimeException error) {
            throw new IOException("GitHub gave an answer that makes no sense", error);
        }
    }

    private Optional<Release> read(JsonObject release) {
        for (JsonElement element : release.getAsJsonArray("assets")) {
            JsonObject file = element.getAsJsonObject();
            Optional<Version> version = Version.ofFile(file.get("name").getAsString());
            String address = file.get("browser_download_url").getAsString();
            JsonElement digest = file.get("digest");

            // Without a checksum there is no way to know that the file arrived in one piece.
            if (version.isEmpty() || !address.startsWith(downloads) || digest == null || digest.isJsonNull()
                    || !digest.getAsString().startsWith("sha256:")) {
                continue;
            }

            return Optional.of(new Release(version.get(), URI.create(address), digest.getAsString().substring(7)));
        }

        return Optional.empty();
    }

    /** Puts the release into the mods folder. Nothing changes there when anything goes wrong. */
    public Path install(Release release, Path mods) throws IOException, InterruptedException {
        Path target = mods.resolve(release.version.fileName());

        if (Files.exists(target)) {
            return target;
        }

        HttpRequest request = HttpRequest.newBuilder(release.file)
                .timeout(Duration.ofMinutes(2))
                .header("User-Agent", "Orogen")
                .build();
        // The game only looks at files that end with .jar.
        Path part = Files.createTempFile(mods, "orogen-", ".part");

        try {
            HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(part));

            if (response.statusCode() != 200) {
                throw new IOException("GitHub answered with " + response.statusCode());
            }

            check(part, release);
            return Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private static void check(Path file, Release release) throws IOException {
        if (Files.size(file) > LARGEST_FILE) {
            throw new IOException("The file is too large to be this mod");
        }

        String sha256;

        try {
            sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("Every Java has to support this", error);
        }

        if (!sha256.equalsIgnoreCase(release.sha256)) {
            throw new IOException("The file is damaged");
        }

        try (ZipFile jar = new ZipFile(file.toFile())) {
            ZipEntry info = jar.getEntry("META-INF/neoforge.mods.toml");

            if (info == null) {
                throw new IOException("The file is not a mod");
            }

            String text = new String(jar.getInputStream(info).readAllBytes(), StandardCharsets.UTF_8);

            // A file with another version inside would be downloaded again at every start.
            if (!text.contains("modId = \"orogen\"") || !text.contains("version = \"" + release.version + "\"")) {
                throw new IOException("The file is another mod or version than it says");
            }
        }
    }

    /**
     * Deletes older versions of this mod.
     *
     * @return the files that could not be deleted, because something still uses them
     */
    public static List<Path> removeOlder(Version current, Path mods) throws IOException {
        List<Path> older;

        try (Stream<Path> files = Files.list(mods)) {
            older = files.filter(file -> Version.ofFile(file.getFileName().toString())
                    .filter(version -> version.compareTo(current) < 0).isPresent()).toList();
        }

        return older.stream().filter(file -> {
            try {
                Files.delete(file);
                return false;
            } catch (IOException error) {
                return true;
            }
        }).toList();
    }
}
