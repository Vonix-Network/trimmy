package network.vonix.trimmy;

import network.vonix.trimmy.data.Json;
import network.vonix.trimmy.data.Toml;
import network.vonix.trimmy.dimension.DimensionPolicy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Trimmy configuration, stored as {@code config/trimmy.toml}. Kept in its own class so the
 * trim engine and tests do not depend on Minecraft classes and no third-party config
 * library is required at runtime.
 *
 * <p>The file is TOML:
 * <pre>
 * inhabitedTimeTicks = 6000
 * confirmTimeoutSeconds = 60
 * deniedDimensions = ["minecraft:the_end"]
 * </pre>
 *
 * <p>If a legacy {@code trimmy.json} exists it is read once as a migration source and
 * the values are written to {@code trimmy.toml}; the JSON file is never written again.
 *
 * <p>When the config file cannot be parsed the configuration falls back to safe defaults
 * and marks itself broken, which makes {@link DimensionPolicy} refuse every dimension
 * (fail closed) rather than trimming something the operator did not intend.
 */
public final class TrimmyConfig {

    public static final String FILE_NAME = "trimmy.toml";
    public static final String LEGACY_FILE_NAME = "trimmy.json";

    public int inhabitedTimeTicks = 6000;
    public int confirmTimeoutSeconds = 60;
    public List<String> deniedDimensions = new ArrayList<>();
    public List<String> allowedDimensions = new ArrayList<>();
    public boolean allowUnknownDimensions = false;

    private transient Path file;
    private transient boolean configBroken;
    private transient String configError = "";

    public static TrimmyConfig load(final Path configDirectory) {
        final TrimmyConfig config = new TrimmyConfig();
        config.file = configDirectory.resolve(FILE_NAME);
        config.reload();
        return config;
    }

    public synchronized void reload() {
        if (file == null) {
            return;
        }
        configBroken = false;
        configError = "";
        if (!Files.exists(file)) {
            migrateLegacyJson();
            if (!Files.exists(file)) {
                save();
            }
            return;
        }
        try {
            final String text = Files.readString(file, StandardCharsets.UTF_8);
            applyToml(Toml.parse(text));
        } catch (final IOException | RuntimeException e) {
            failClosed(e);
        }
    }

    private void applyToml(final Map<String, Object> values) {
        inhabitedTimeTicks = Math.max(0, intValue(values.get("inhabitedTimeTicks"), 6000));
        confirmTimeoutSeconds = Math.max(10, Math.min(600,
                intValue(values.get("confirmTimeoutSeconds"), 60)));
        deniedDimensions = stringList(values.get("deniedDimensions"));
        allowedDimensions = stringList(values.get("allowedDimensions"));
        allowUnknownDimensions = booleanValue(values.get("allowUnknownDimensions"), false);
    }

    /**
     * Reads a legacy {@code trimmy.json} once so an upgrade does not silently reset the
     * operator's threshold. Only the fields that exist in the new format are migrated.
     */
    private void migrateLegacyJson() {
        if (file == null || file.getParent() == null) {
            return;
        }
        final Path legacy = file.getParent().resolve(LEGACY_FILE_NAME);
        if (!Files.exists(legacy)) {
            return;
        }
        try {
            final String json = Files.readString(legacy, StandardCharsets.UTF_8);
            final Object parsed = Json.parse(json);
            if (!(parsed instanceof Map)) {
                return;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> map = (Map<String, Object>) parsed;
            inhabitedTimeTicks = Math.max(0, intValue(map.get("inhabitedTimeTicks"), 6000));
            confirmTimeoutSeconds = Math.max(10, Math.min(600,
                    intValue(map.get("confirmTimeoutSeconds"), 60)));
            TrimmyLog.info("Migrated legacy {} into {}; delete the JSON file when convenient.",
                    LEGACY_FILE_NAME, FILE_NAME);
            save();
        } catch (final IOException | RuntimeException e) {
            TrimmyLog.warn("Could not read legacy {}: {}; using defaults", LEGACY_FILE_NAME, e.getMessage());
        }
    }

    private void failClosed(final Exception e) {
        TrimmyLog.warn("Could not read {}: {}; using defaults and refusing every dimension until the "
                + "file is fixed", file, e.getMessage());
        inhabitedTimeTicks = 6000;
        confirmTimeoutSeconds = 60;
        deniedDimensions = new ArrayList<>();
        allowedDimensions = new ArrayList<>();
        allowUnknownDimensions = false;
        configBroken = true;
        configError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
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

    private static boolean booleanValue(final Object value, final boolean fallback) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value == null) {
            return fallback;
        }
        throw new IllegalArgumentException("expected a boolean, got " + value.getClass().getSimpleName());
    }

    private static List<String> stringList(final Object value) {
        if (value == null) {
            return new ArrayList<>();
        }
        if (!(value instanceof List)) {
            throw new IllegalArgumentException("expected an array of strings, got "
                    + value.getClass().getSimpleName());
        }
        final Set<String> unique = new LinkedHashSet<>();
        for (final Object entry : (List<?>) value) {
            if (entry == null) {
                continue;
            }
            if (!(entry instanceof String)) {
                throw new IllegalArgumentException("expected an array of strings, found "
                        + entry.getClass().getSimpleName());
            }
            final String text = ((String) entry).trim();
            if (!text.isEmpty()) {
                unique.add(text);
            }
        }
        return new ArrayList<>(unique);
    }

    public synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            final StringBuilder toml = new StringBuilder();
            toml.append("# Trimmy configuration.\n");
            toml.append("# This file is TOML; keys are bare, values are quoted strings, numbers or arrays.\n");
            toml.append("\n");
            toml.append("# Default inclusive maximum InhabitedTime in ticks (20 ticks = 1 second).\n");
            toml.append("inhabitedTimeTicks = ").append(inhabitedTimeTicks).append("\n");
            toml.append("\n");
            toml.append("# How long a trim confirmation stays valid, in seconds (clamped to 10..600).\n");
            toml.append("confirmTimeoutSeconds = ").append(confirmTimeoutSeconds).append("\n");
            toml.append("\n");
            toml.append("# Dimensions that are never trimmed. A trim targeting one of these is refused.\n");
            toml.append("deniedDimensions = ").append(renderList(deniedDimensions)).append("\n");
            toml.append("\n");
            toml.append("# Dimensions explicitly allowed to be trimmed, even if Trimmy does not\n");
            toml.append("# recognise them as ordinary world dimensions.\n");
            toml.append("allowedDimensions = ").append(renderList(allowedDimensions)).append("\n");
            toml.append("\n");
            toml.append("# When true, dimensions Trimmy cannot classify are trimmed as well.\n");
            toml.append("# Keep this false so unknown dimensions are skipped (fail closed).\n");
            toml.append("allowUnknownDimensions = ").append(allowUnknownDimensions).append("\n");
            Files.writeString(file, toml.toString(), StandardCharsets.UTF_8);
        } catch (final IOException e) {
            TrimmyLog.warn("Could not write {}: {}", file, e.getMessage());
        }
    }

    private static String renderList(final List<String> values) {
        final StringBuilder builder = new StringBuilder("[");
        if (values != null) {
            for (int i = 0; i < values.size(); ++i) {
                if (i > 0) {
                    builder.append(", ");
                }
                builder.append(Toml.quote(values.get(i)));
            }
        }
        builder.append(']');
        return builder.toString();
    }

    public int getInhabitedTimeTicks() {
        return inhabitedTimeTicks;
    }

    public int getConfirmTimeoutSeconds() {
        return confirmTimeoutSeconds;
    }

    /** Dimension ids the operator never wants trimmed. */
    public List<String> getDeniedDimensions() {
        return Collections.unmodifiableList(deniedDimensions);
    }

    /** Dimension ids the operator explicitly allows to be trimmed. */
    public List<String> getAllowedDimensions() {
        return Collections.unmodifiableList(allowedDimensions);
    }

    /** True when unrecognized dimensions may be trimmed. */
    public boolean isAllowUnknownDimensions() {
        return allowUnknownDimensions;
    }

    /** True when the config file could not be parsed; every dimension is then refused. */
    public boolean isConfigBroken() {
        return configBroken;
    }

    /** The parse error that broke the config, or an empty string. */
    public String getConfigError() {
        return configError;
    }

    /** Builds the dimension policy described by this configuration. */
    public DimensionPolicy toDimensionPolicy() {
        return new DimensionPolicy(deniedDimensions, allowedDimensions, allowUnknownDimensions, configBroken);
    }
}
