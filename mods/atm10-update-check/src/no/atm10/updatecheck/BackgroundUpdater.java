package no.atm10.updatecheck;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;

/**
 * Starts the player's installed ATM10 updater (Windows scheduled task or macOS LaunchAgent). The request file
 * tells that run to wait for the game to close instead of postponing the update to its next scheduled run.
 */
final class BackgroundUpdater {
    private static final String WINDOWS_TASK = "ATM10 Updater";
    private static final String MAC_AGENT = "com.github.petterblaasmo.atm10-updater";
    private static final String REQUEST_FILE_NAME = "update-requested";
    private static final long COMMAND_TIMEOUT_SECONDS = 10;

    private BackgroundUpdater() {
    }

    static boolean isInstalled() {
        return switch (Util.getPlatform()) {
            case WINDOWS -> succeeds(List.of("schtasks.exe", "/Query", "/TN", WINDOWS_TASK));
            case OSX -> Files.isRegularFile(home().resolve("Library/LaunchAgents/" + MAC_AGENT + ".plist"));
            default -> false;
        };
    }

    static void requestUpdate() throws IOException {
        Path requestFile = installDir().orElseThrow(() -> new IOException("no background updater on this system"))
                .resolve(REQUEST_FILE_NAME);
        Files.createDirectories(requestFile.getParent());
        Files.writeString(requestFile, Instant.now().toString());
        List<String> start = Util.getPlatform() == Util.OS.WINDOWS
                ? List.of("schtasks.exe", "/Run", "/TN", WINDOWS_TASK)
                : List.of("/bin/launchctl", "kickstart", "gui/" + userId() + "/" + MAC_AGENT);
        if (!succeeds(start)) {
            Files.deleteIfExists(requestFile);
            throw new IOException("could not start the background updater: " + String.join(" ", start));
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
        return new String(process.getInputStream().readAllBytes()).trim();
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
