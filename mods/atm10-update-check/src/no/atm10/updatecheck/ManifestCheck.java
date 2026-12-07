package no.atm10.updatecheck;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Mirrors Get-PendingChanges in ATM10-Updater.cmd: what the updater would install or remove. Read-only. */
final class ManifestCheck {
    static final String RELEASE_PAGE = "https://github.com/petterblaasmo/atm10-client-mods/releases/latest";
    private static final String MANIFEST_URL = Optional.ofNullable(System.getenv("ATM10_MANIFEST_URL"))
            .orElse(RELEASE_PAGE + "/download/manifest.json");
    private static final int SUPPORTED_SCHEMA = 1;
    private static final String STATE_FILE_NAME = ".atm10-updater-state.json";
    private static final Pattern ALLOWED_PATH = Pattern.compile("^mods/[A-Za-z0-9._+\\-]+\\.jar$");
    private static final Pattern ALLOWED_REPLACES = Pattern.compile("^[A-Za-z0-9._+\\-]{3,}\\*?[A-Za-z0-9._+\\-]*\\.jar$");
    private static final Pattern ALLOWED_SHA256 = Pattern.compile("^[0-9a-f]{64}$");
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    private ManifestCheck() {
    }

    static Optional<PendingUpdate> findPendingUpdate(Path gameDir) throws IOException, InterruptedException {
        JsonObject manifest = JsonParser.parseString(download()).getAsJsonObject();
        if (manifest.get("schema").getAsInt() != SUPPORTED_SCHEMA) {
            throw new IOException("unsupported manifest schema " + manifest.get("schema"));
        }
        Path modsDir = gameDir.resolve("mods");
        List<JsonObject> files = manifest.getAsJsonArray("files").asList().stream().map(JsonElement::getAsJsonObject).toList();
        Set<String> wanted = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        int installs = 0;
        Set<Path> removals = new LinkedHashSet<>();
        for (JsonObject file : files) {
            String path = require(file, "path", ALLOWED_PATH);
            wanted.add(path);
            Path target = gameDir.resolve(path);
            if (!Files.isRegularFile(target) || !sha256(target).equals(require(file, "sha256", ALLOWED_SHA256))) {
                installs++;
            }
            if (file.has("replaces")) {
                removals.addAll(otherVersions(modsDir, require(file, "replaces", ALLOWED_REPLACES), target.getFileName()));
            }
        }
        for (String managed : managedPaths(modsDir.resolve(STATE_FILE_NAME))) {
            Path stale = gameDir.resolve(managed);
            if (ALLOWED_PATH.matcher(managed).matches() && !wanted.contains(managed) && Files.isRegularFile(stale)) {
                removals.add(stale);
            }
        }
        if (installs + removals.size() == 0) {
            return Optional.empty();
        }
        String version = manifest.get("version").getAsString();
        return Optional.of(new PendingUpdate(version, installs, removals.size(), BackgroundUpdater.managesInstance(gameDir)));
    }

    private static String download() throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(TIMEOUT)
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(MANIFEST_URL))
                .timeout(TIMEOUT)
                .header("User-Agent", "ATM10-UpdateCheck/1.0")
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("manifest download returned HTTP " + response.statusCode());
        }
        return response.body();
    }

    private static String require(JsonObject object, String key, Pattern allowed) throws IOException {
        String value = object.get(key).getAsString();
        if (!allowed.matcher(value).matches()) {
            throw new IOException("refusing unsafe manifest " + key + ": " + value);
        }
        return value;
    }

    private static Set<Path> otherVersions(Path modsDir, String pattern, Path keep) throws IOException {
        Set<Path> matches = new LinkedHashSet<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, pattern)) {
            for (Path candidate : stream) {
                if (Files.isRegularFile(candidate) && !Files.isHidden(candidate) && !candidate.getFileName().equals(keep)) {
                    matches.add(candidate);
                }
            }
        }
        return matches;
    }

    private static List<String> managedPaths(Path stateFile) {
        try {
            String text = Files.readString(stateFile, StandardCharsets.UTF_8).replace("﻿", "");
            JsonArray managed = JsonParser.parseString(text).getAsJsonObject().getAsJsonArray("managed");
            return managed.asList().stream().map(JsonElement::getAsString).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = in.read(buffer)) != -1; ) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
