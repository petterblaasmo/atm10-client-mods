package no.atm10.updatecheck;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;

/**
 * Starts the player's installed ATM10 updater (Windows scheduled task or macOS LaunchAgent). The request file holds
 * the game's process id: that run waits for the game to exit instead of postponing the update to its next run.
 */
final class BackgroundUpdater {
    private static final String WINDOWS_TASK = "ATM10 Updater";
    private static final String MAC_AGENT = "com.github.petterblaasmo.atm10-updater";
    private static final String REQUEST_FILE_NAME = "update-requested";
    private static final String MAC_INSTANCE_SETTING = "instance=";
    private static final long COMMAND_TIMEOUT_SECONDS = 10;

    private BackgroundUpdater() {
    }

    /** True when an installed background updater syncs exactly this game directory. */
    static boolean managesInstance(Path gameDir) {
        return isInstalled() && savedInstance().filter(saved -> isSameFile(saved, gameDir)).isPresent();
    }

    static void requestUpdate() throws IOException {
        Path requestFile = installDir().orElseThrow(() -> new IOException("no background updater on this system"))
                .resolve(REQUEST_FILE_NAME);
        Files.createDirectories(requestFile.getParent());
        Files.writeString(requestFile, Long.toString(ProcessHandle.current().pid()));
        List<String> start = Util.getPlatform() == Util.OS.WINDOWS
                ? List.of("schtasks.exe", "/Run", "/TN", WINDOWS_TASK)
                : List.of("/bin/launchctl", "kickstart", "gui/" + userId() + "/" + MAC_AGENT);
        if (!succeeds(start)) {
            Files.deleteIfExists(requestFile);
            throw new IOException("could not start the background updater: " + String.join(" ", start));
        }
    }

    private static boolean isInstalled() {
        return switch (Util.getPlatform()) {
            case WINDOWS -> succeeds(List.of("schtasks.exe", "/Query", "/TN", WINDOWS_TASK));
            case OSX -> Files.isRegularFile(home().resolve("Library/LaunchAgents/" + MAC_AGENT + ".plist"));
            default -> false;
        };
    }

    private static Optional<Path> savedInstance() {
        try {
            return switch (Util.getPlatform()) {
                case WINDOWS -> Optional.ofNullable(System.getenv("APPDATA"))
                        .map(dir -> Path.of(dir, "ATM10-Updater", "settings.json"))
                        .map(BackgroundUpdater::readWindowsInstance);
                case OSX -> Files.readAllLines(installDir().orElseThrow().resolve("settings"), StandardCharsets.UTF_8).stream()
                        .filter(line -> line.startsWith(MAC_INSTANCE_SETTING))
                        .map(line -> Path.of(line.substring(MAC_INSTANCE_SETTING.length())))
                        .findFirst();
                default -> Optional.empty();
            };
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static Path readWindowsInstance(Path settingsFile) {
        try {
            String text = Files.readString(settingsFile, StandardCharsets.UTF_8).replace("﻿", "");
            return Path.of(JsonParser.parseString(text).getAsJsonObject().get("instance").getAsString());
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isSameFile(Path a, Path b) {
        try {
            return Files.isSameFile(a, b);
        } catch (IOException e) {
            return false;
        }
    }

    private static Optional<Path> installDir() {
        return switch (Util.getPlatform()) {
            case WINDOWS -> Optional.ofNullable(System.getenv("LOCALAPPDATA")).map(dir -> Path.of(dir, "ATM10-Updater"));
            case OSX -> Optional.of(home().resolve("Library/Application Support/ATM10-Updater"));
            default -> Optional.empty();
        };
    }

    private static Path home() {
        return Path.of(System.getProperty("user.home"));
    }

    private static String userId() throws IOException {
        Process process = new ProcessBuilder("/usr/bin/id", "-u").redirectErrorStream(true).start();
        return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
    }

    private static boolean succeeds(List<String> command) {
        try {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
