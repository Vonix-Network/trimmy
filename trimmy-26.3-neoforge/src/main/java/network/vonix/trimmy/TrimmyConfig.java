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
import java.util.Locale;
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

    /**
     * Backup hook run before every real trim and via {@code /trimmy backup}. Empty
     * disables it; a real trim with a configured hook that fails is aborted before
     * anything is deleted.
     */
    public String backupCommand = "";
    /** Wall-clock budget for the backup hook, clamped to 10..3600 seconds. */
    public long backupTimeoutSeconds = 600;
    /** When true (default) every dry-run and real trim writes a JSON report file. */
    public boolean exportReports = true;

    /** Scheduled automatic trims; see {@code docs/CONFIGURATION.md}. Disabled by default. */
    public boolean scheduleEnabled = false;
    /** Minutes between scheduled runs; the first run happens one interval after startup. */
    public long scheduleIntervalMinutes = 1440;
    /** Warning lead time in minutes before a scheduled run (0 disables the warning). */
    public long scheduleWarningMinutes = 5;
    /** {@code inhabited} or {@code unclaimed}. */
    public String scheduleMode = "inhabited";
    /** Inhabited bound for scheduled runs in inhabited mode (0 = delete nothing below 0). */
    public long scheduleInhabitedTimeTicks = 6000;
    /** {@code square} or {@code circle}. */
    public String scheduleShape = "square";
    public double scheduleCenterX = 0.0;
    public double scheduleCenterZ = 0.0;
    public double scheduleRadiusX = 0.0;
    public double scheduleRadiusZ = 0.0;
    /** {@code outside} or {@code inside}. */
    public String scheduleSide = "outside";
    /** Scheduled runs are dry-runs unless the operator explicitly opts into real deletion. */
    public boolean scheduleDryRun = true;
    /** Scheduled run starts only when at most this many players are online (0 = empty server). */
    public int scheduleMaxOnlinePlayers = 0;
    /** Dimension ids a scheduled run targets; empty means every dimension the policy permits. */
    public List<String> scheduleDimensions = new ArrayList<>();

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
        backupCommand = stringValue(values.get("backupCommand"), "");
        backupTimeoutSeconds = Math.max(10, Math.min(3600,
                longValue(values.get("backupTimeoutSeconds"), 600)));
        exportReports = booleanValue(values.get("exportReports"), true);

        scheduleEnabled = booleanValue(values.get("schedule.enabled"), false);
        scheduleIntervalMinutes = Math.max(15,
                longValue(values.get("schedule.intervalMinutes"), 1440));
        scheduleWarningMinutes = Math.max(0, Math.min(60,
                longValue(values.get("schedule.warningMinutes"), 5)));
        scheduleMode = stringValue(values.get("schedule.mode"), "inhabited").toLowerCase(Locale.ROOT);
        scheduleInhabitedTimeTicks = Math.max(0,
                longValue(values.get("schedule.inhabitedTimeTicks"), 6000));
        scheduleShape = stringValue(values.get("schedule.shape"), "square").toLowerCase(Locale.ROOT);
        scheduleCenterX = doubleValue(values.get("schedule.centerX"), 0.0);
        scheduleCenterZ = doubleValue(values.get("schedule.centerZ"), 0.0);
        scheduleRadiusX = Math.max(0, doubleValue(values.get("schedule.radiusX"), 0.0));
        scheduleRadiusZ = Math.max(0, doubleValue(values.get("schedule.radiusZ"), 0.0));
        scheduleSide = stringValue(values.get("schedule.side"), "outside").toLowerCase(Locale.ROOT);
        scheduleDryRun = booleanValue(values.get("schedule.dryRun"), true);
        scheduleMaxOnlinePlayers = Math.max(0,
                intValue(values.get("schedule.maxOnlinePlayers"), 0));
        scheduleDimensions = stringList(values.get("schedule.dimensions"));

        // A schedule that is configured with values Trimmy does not recognise is disabled
        // (fail closed for the automated path) instead of guessing what was meant.
        if (!"inhabited".equals(scheduleMode) && !"unclaimed".equals(scheduleMode)) {
            TrimmyLog.warn("schedule.mode '{}' is not inhabited|unclaimed; the schedule is disabled", scheduleMode);
            scheduleEnabled = false;
        }
        if (!"square".equals(scheduleShape) && !"circle".equals(scheduleShape)) {
            TrimmyLog.warn("schedule.shape '{}' is not square|circle; the schedule is disabled", scheduleShape);
            scheduleEnabled = false;
        }
        if (!"outside".equals(scheduleSide) && !"inside".equals(scheduleSide)) {
            TrimmyLog.warn("schedule.side '{}' is not outside|inside; the schedule is disabled", scheduleSide);
            scheduleEnabled = false;
        }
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
        backupCommand = "";
        backupTimeoutSeconds = 600;
        exportReports = true;
        scheduleEnabled = false;
        scheduleIntervalMinutes = 1440;
        scheduleWarningMinutes = 5;
        scheduleMode = "inhabited";
        scheduleInhabitedTimeTicks = 6000;
        scheduleShape = "square";
        scheduleCenterX = 0.0;
        scheduleCenterZ = 0.0;
        scheduleRadiusX = 0.0;
        scheduleRadiusZ = 0.0;
        scheduleSide = "outside";
        scheduleDryRun = true;
        scheduleMaxOnlinePlayers = 0;
        scheduleDimensions = new ArrayList<>();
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

    private static String stringValue(final Object value, final String fallback) {
        if (value instanceof String) {
            return (String) value;
        }
        if (value == null) {
            return fallback;
        }
        throw new IllegalArgumentException("expected a string, got " + value.getClass().getSimpleName());
    }

    private static long longValue(final Object value, final long fallback) {
        if (value instanceof Number) {
            final long number = ((Number) value).longValue();
            if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("config number out of range");
            }
            return number;
        }
        if (value == null) {
            return fallback;
        }
        throw new IllegalArgumentException("expected a number, got " + value.getClass().getSimpleName());
    }

    private static double doubleValue(final Object value, final double fallback) {
        if (value instanceof Number) {
            final double number = ((Number) value).doubleValue();
            if (!Double.isFinite(number)) {
                throw new IllegalArgumentException("config number is not finite");
            }
            return number;
        }
        if (value == null) {
            return fallback;
        }
        throw new IllegalArgumentException("expected a number, got " + value.getClass().getSimpleName());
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
            toml.append("\n");
            toml.append("# Backup command run before every real trim and via /trimmy backup.\n");
            toml.append("# Empty disables the hook; a failing hook aborts the trim before anything is deleted.\n");
            toml.append("backupCommand = ").append(Toml.quote(backupCommand)).append("\n");
            toml.append("\n");
            toml.append("# Seconds the backup command may run before it is killed (clamped to 10..3600).\n");
            toml.append("backupTimeoutSeconds = ").append(backupTimeoutSeconds).append("\n");
            toml.append("\n");
            toml.append("# Write a JSON report after every dry-run and real trim.\n");
            toml.append("exportReports = ").append(exportReports).append("\n");
            toml.append("\n");
            toml.append("# Scheduled automatic trims. Disabled by default; scheduled runs are dry-runs\n");
            toml.append("# unless schedule.dryRun is explicitly set to false.\n");
            toml.append("[schedule]\n");
            toml.append("enabled = ").append(scheduleEnabled).append("\n");
            toml.append("intervalMinutes = ").append(scheduleIntervalMinutes).append("\n");
            toml.append("warningMinutes = ").append(scheduleWarningMinutes).append("\n");
            toml.append("mode = ").append(Toml.quote(scheduleMode)).append("\n");
            toml.append("inhabitedTimeTicks = ").append(scheduleInhabitedTimeTicks).append("\n");
            toml.append("shape = ").append(Toml.quote(scheduleShape)).append("\n");
            toml.append("centerX = ").append(scheduleCenterX).append("\n");
            toml.append("centerZ = ").append(scheduleCenterZ).append("\n");
            toml.append("radiusX = ").append(scheduleRadiusX).append("\n");
            toml.append("radiusZ = ").append(scheduleRadiusZ).append("\n");
            toml.append("side = ").append(Toml.quote(scheduleSide)).append("\n");
            toml.append("dryRun = ").append(scheduleDryRun).append("\n");
            toml.append("maxOnlinePlayers = ").append(scheduleMaxOnlinePlayers).append("\n");
            toml.append("dimensions = ").append(renderList(scheduleDimensions)).append("\n");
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

    /** The backup hook command; empty when no hook is configured. */
    public String getBackupCommand() {
        return backupCommand;
    }

    /** Wall-clock budget for the backup hook in seconds. */
    public long getBackupTimeoutSeconds() {
        return backupTimeoutSeconds;
    }

    /** True when JSON reports are written after every run. */
    public boolean isExportReports() {
        return exportReports;
    }

    /** True when scheduled automatic trims are enabled. */
    public boolean isScheduleEnabled() {
        return scheduleEnabled;
    }

    /** Minutes between scheduled runs. */
    public long getScheduleIntervalMinutes() {
        return scheduleIntervalMinutes;
    }

    /** Warning lead time in minutes before a scheduled run. */
    public long getScheduleWarningMinutes() {
        return scheduleWarningMinutes;
    }

    /** Scheduled mode: {@code inhabited} or {@code unclaimed}. */
    public String getScheduleMode() {
        return scheduleMode;
    }

    /** Inhabited bound for scheduled runs in inhabited mode. */
    public long getScheduleInhabitedTimeTicks() {
        return scheduleInhabitedTimeTicks;
    }

    /** Scheduled selection shape: {@code square} or {@code circle}. */
    public String getScheduleShape() {
        return scheduleShape;
    }

    public double getScheduleCenterX() {
        return scheduleCenterX;
    }

    public double getScheduleCenterZ() {
        return scheduleCenterZ;
    }

    public double getScheduleRadiusX() {
        return scheduleRadiusX;
    }

    public double getScheduleRadiusZ() {
        return scheduleRadiusZ;
    }

    /** Scheduled selection side: {@code outside} or {@code inside}. */
    public String getScheduleSide() {
        return scheduleSide;
    }

    /** True when scheduled runs scan without deleting. */
    public boolean isScheduleDryRun() {
        return scheduleDryRun;
    }

    /** Maximum players allowed online for a scheduled run to start. */
    public int getScheduleMaxOnlinePlayers() {
        return scheduleMaxOnlinePlayers;
    }

    /** Dimension ids a scheduled run targets; empty means every permitted dimension. */
    public List<String> getScheduleDimensions() {
        return Collections.unmodifiableList(scheduleDimensions);
    }
}
