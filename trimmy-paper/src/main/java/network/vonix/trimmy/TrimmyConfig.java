package network.vonix.trimmy;

import network.vonix.trimmy.data.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Trimmy configuration, stored as {@code config/trimmy.json}. Kept in its own class so the
 * trim engine and tests do not depend on Minecraft classes and no third-party JSON library
 * is required at runtime.
 */
public final class TrimmyConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("trimmy");

    public int inhabitedTimeTicks = 6000;
    public int confirmTimeoutSeconds = 60;

    private transient Path file;

    public static TrimmyConfig load(final Path configDirectory) {
        final TrimmyConfig config = new TrimmyConfig();
        config.file = configDirectory.resolve("trimmy.json");
        config.reload();
        return config;
    }

    public synchronized void reload() {
        if (file == null) {
            return;
        }
        if (!Files.exists(file)) {
            save();
            return;
        }
        try {
            final String json = Files.readString(file, StandardCharsets.UTF_8);
            final Object parsed = Json.parse(json);
            if (parsed instanceof Map) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> map = (Map<String, Object>) parsed;
                inhabitedTimeTicks = Math.max(0, intValue(map.get("inhabitedTimeTicks"), 6000));
                confirmTimeoutSeconds = Math.max(10, Math.min(600,
                        intValue(map.get("confirmTimeoutSeconds"), 60)));
            } else if (parsed != null) {
                throw new IllegalArgumentException("config root must be a JSON object");
            }
        } catch (final IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}: {}; using defaults", file, e.getMessage());
            inhabitedTimeTicks = 6000;
            confirmTimeoutSeconds = 60;
            save();
        }
    }

    private static int intValue(final Object value, final int fallback) {
        if (value instanceof Number) {
            final long number = ((Number) value).longValue();
            if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("config number out of range");
            }
            return (int) number;
        }
        if (value == null) {
            return fallback;
        }
        throw new IllegalArgumentException("expected a number, got " + value.getClass().getSimpleName());
    }

    public synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            final String json = "{\n"
                    + "  \"inhabitedTimeTicks\": " + inhabitedTimeTicks + ",\n"
                    + "  \"confirmTimeoutSeconds\": " + confirmTimeoutSeconds + "\n"
                    + "}\n";
            Files.writeString(file, json, StandardCharsets.UTF_8);
        } catch (final IOException e) {
            LOGGER.warn("Could not write {}: {}", file, e.getMessage());
        }
    }

    public int getInhabitedTimeTicks() {
        return inhabitedTimeTicks;
    }

    public int getConfirmTimeoutSeconds() {
        return confirmTimeoutSeconds;
    }
}
