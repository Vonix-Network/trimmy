package network.vonix.trimmy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Trimmy configuration, stored as {@code config/trimmy.json}. Kept in its own class so the
 * trim engine and tests do not depend on Minecraft classes.
 */
public final class TrimmyConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("trimmy");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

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
            final TrimmyConfig parsed = GSON.fromJson(json, TrimmyConfig.class);
            if (parsed != null) {
                inhabitedTimeTicks = Math.max(0, parsed.inhabitedTimeTicks);
                confirmTimeoutSeconds = Math.max(10, Math.min(600, parsed.confirmTimeoutSeconds));
            }
        } catch (final IOException | JsonParseException e) {
            LOGGER.warn("Could not read {}: {}; using defaults", file, e.getMessage());
            inhabitedTimeTicks = 6000;
            confirmTimeoutSeconds = 60;
            save();
        }
    }

    public synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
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
