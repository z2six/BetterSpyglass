package net.z2six.betterspyglass.stream;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;

public final class SpyglassDebugFileLog {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final long CHANGE_LOG_INTERVAL_MILLIS = 1_000L;
    private static final long HEARTBEAT_LOG_INTERVAL_MILLIS = 5_000L;
    private static final Map<String, Long> LAST_RUNTIME_LOG_AT = new HashMap<>();
    private static String lastSnapshot = "";
    private static boolean lastActive;
    private static long lastWriteAtMillis;

    private SpyglassDebugFileLog() {}

    public static void accept(SpyglassDebugPayload payload) {
        long now = System.currentTimeMillis();
        String snapshot = String.join(" | ", payload.lines());
        boolean activeChanged = payload.active() != lastActive;
        boolean snapshotChanged = !snapshot.equals(lastSnapshot);

        if (!activeChanged) {
            long minInterval = snapshotChanged ? CHANGE_LOG_INTERVAL_MILLIS : HEARTBEAT_LOG_INTERVAL_MILLIS;
            if (now - lastWriteAtMillis < minInterval) {
                return;
            }
        }

        append(snapshot);
        lastSnapshot = snapshot;
        lastActive = payload.active();
        lastWriteAtMillis = now;
    }

    public static void logRuntime(String message) {
        append(message);
    }

    public static void logRuntimeThrottled(String key, String message, long intervalMillis) {
        long now = System.currentTimeMillis();
        Long lastLoggedAt = LAST_RUNTIME_LOG_AT.get(key);
        if (lastLoggedAt != null && now - lastLoggedAt < intervalMillis) {
            return;
        }

        LAST_RUNTIME_LOG_AT.put(key, now);
        append(message);
    }

    private static void append(String message) {
        try {
            Path logPath = Minecraft.getInstance().gameDirectory.toPath().resolve("logs").resolve("latest.log");
            Files.createDirectories(logPath.getParent());
            String line = "[" + LocalTime.now().format(TIME_FORMAT) + "] [Render thread/INFO] [BetterSpyglass/]: " + message + System.lineSeparator();
            Files.writeString(logPath, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }
}
