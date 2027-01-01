package network.vonix.trimmy.dimension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Decides whether Trimmy may trim a dimension.
 *
 * <p>The policy is deliberately conservative and fails closed. A dimension is only
 * trimmable when Trimmy is confident it is an ordinary world dimension:
 *
 * <ol>
 *   <li>A dimension listed in the operator's {@code deniedDimensions} is never trimmed.</li>
 *   <li>A dimension listed in {@code allowedDimensions} is trimmable (explicit opt-in).</li>
 *   <li>A dimension that looks like a personal or per-player dimension (compact machines,
 *       pocket dimensions, per-player worlds, anything carrying a player UUID) is skipped.</li>
 *   <li>The three vanilla dimensions are always trimmable.</li>
 *   <li>Anything else is skipped as unrecognized unless {@code allowUnknownDimensions} is on.</li>
 * </ol>
 *
 * <p>All matching is done on a normalized key: the dimension id lower-cased, the namespace
 * dropped and dashes turned into underscores. So {@code minecraft:the-nether},
 * {@code the_nether} and {@code THE_NETHER} all refer to the same dimension.
 */
public final class DimensionPolicy {

    /** Outcome of a dimension check. */
    public enum Decision {
        /** The dimension may be trimmed. */
        ALLOWED("allowed", "allowed"),
        /** The operator denied the dimension explicitly. */
        DENIED_BY_CONFIG("denied_by_config", "denied by config"),
        /** The dimension looks like a personal or per-player dimension. */
        PERSONAL_DIMENSION("personal_dimension", "personal or per-player dimension"),
        /** Trimmy cannot tell that this is an ordinary world dimension. */
        UNKNOWN_DIMENSION("unknown_dimension", "unrecognized dimension"),
        /** The Trimmy configuration itself could not be parsed, so nothing is safe to trim. */
        CONFIG_ERROR("config_error", "configuration error");

        private final String label;
        private final String description;

        Decision(final String label, final String description) {
            this.label = label;
            this.description = description;
        }

        /** Machine-friendly label, e.g. {@code denied_by_config}. */
        public String label() {
            return label;
        }

        /** Human readable summary of the decision. */
        public String description() {
            return description;
        }

        /** True when the dimension may be trimmed. */
        public boolean isAllowed() {
            return this == ALLOWED;
        }

        /** True when the dimension must never be trimmed, whatever else is configured. */
        public boolean isHardRefusal() {
            return this == DENIED_BY_CONFIG || this == CONFIG_ERROR;
        }
    }

    private static final Set<String> VANILLA = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "minecraft:overworld", "minecraft:the_nether", "minecraft:the_end")));

    private static final List<String> PERSONAL_KEYWORDS = Collections.unmodifiableList(Arrays.asList(
            "compactmachine", "compact_machine", "compact-machines", "compactmachines",
            "pocket", "player", "personal", "private", "instance", "sandbox", "island",
            "perplayer", "per_player"));

    private static final Pattern UUID = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final Set<String> denied;
    private final Set<String> allowed;
    private final boolean allowUnknown;
    private final boolean configBroken;

    public DimensionPolicy(final Collection<String> deniedDimensions,
                           final Collection<String> allowedDimensions,
                           final boolean allowUnknownDimensions,
                           final boolean configBroken) {
        this.denied = keys(deniedDimensions);
        this.allowed = keys(allowedDimensions);
        this.allowUnknown = allowUnknownDimensions;
        this.configBroken = configBroken;
    }

    /** Convenience constructor for the default, strict policy. */
    public DimensionPolicy(final Collection<String> deniedDimensions,
                           final Collection<String> allowedDimensions) {
        this(deniedDimensions, allowedDimensions, false, false);
    }

    private static Set<String> keys(final Collection<String> raw) {
        final Set<String> keys = new LinkedHashSet<>();
        if (raw == null) {
            return keys;
        }
        for (final String value : raw) {
            if (value == null) {
                continue;
            }
            final String trimmed = value.trim();
            if (!trimmed.isEmpty()) {
                keys.add(matchKey(trimmed));
            }
        }
        return keys;
    }

    /**
     * Normalized comparison key: lower-cased, namespace dropped, dashes turned into
     * underscores so {@code minecraft:the-nether} and {@code the_nether} match.
     */
    public static String matchKey(final String dimensionId) {
        if (dimensionId == null) {
            return "";
        }
        String value = dimensionId.trim().toLowerCase(Locale.ROOT);
        final int colon = value.indexOf(':');
        if (colon >= 0) {
            value = value.substring(colon + 1);
        }
        return value.replace('-', '_');
    }

    /** The dimension path without its namespace, lower-cased. */
    public static String pathOf(final String dimensionId) {
        if (dimensionId == null) {
            return "";
        }
        final String value = dimensionId.trim().toLowerCase(Locale.ROOT);
        final int colon = value.indexOf(':');
        return colon >= 0 ? value.substring(colon + 1) : value;
    }

    /**
     * Decides what may happen to a dimension.
     *
     * @param dimensionId canonical dimension id, e.g. {@code minecraft:overworld}
     */
    public Decision decide(final String dimensionId) {
        if (configBroken) {
            return Decision.CONFIG_ERROR;
        }
        final String id = dimensionId == null ? "" : dimensionId.trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty()) {
            return Decision.UNKNOWN_DIMENSION;
        }
        final String key = matchKey(id);
        if (denied.contains(key)) {
            return Decision.DENIED_BY_CONFIG;
        }
        if (isPersonal(id)) {
            // Personal and per-player dimensions are never trimmable, not even when the
            // operator lists them as allowed: allowing them would delete player data.
            return Decision.PERSONAL_DIMENSION;
        }
        if (allowed.contains(key)) {
            return Decision.ALLOWED;
        }
        if (VANILLA.contains(id)) {
            return Decision.ALLOWED;
        }
        if (allowUnknown) {
            return Decision.ALLOWED;
        }
        return Decision.UNKNOWN_DIMENSION;
    }

    /** True when the dimension id or path carries a personal/per-player marker. */
    public static boolean isPersonal(final String dimensionId) {
        final String id = dimensionId == null ? "" : dimensionId.trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty()) {
            return false;
        }
        final String path = pathOf(id);
        if (UUID.matcher(path).find() || UUID.matcher(id).find()) {
            return true;
        }
        for (final String keyword : PERSONAL_KEYWORDS) {
            if (id.contains(keyword) || path.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /** True when the dimension is one of the three vanilla dimensions. */
    public static boolean isVanilla(final String dimensionId) {
        if (dimensionId == null) {
            return false;
        }
        return VANILLA.contains(dimensionId.trim().toLowerCase(Locale.ROOT));
    }

    /** Human readable explanation of a decision, used in command output. */
    public String describe(final Decision decision, final String dimensionId) {
        final String id = dimensionId == null ? "" : dimensionId;
        switch (decision) {
            case DENIED_BY_CONFIG:
                return "Dimension '" + id + "' is listed in deniedDimensions and is never trimmed.";
            case PERSONAL_DIMENSION:
                return "Dimension '" + id + "' looks like a personal or per-player dimension "
                        + "(compact machines, pocket dimensions, per-player worlds); it is skipped.";
            case UNKNOWN_DIMENSION:
                return "Dimension '" + id + "' is not a known world dimension, so it is skipped. "
                        + "Add it to allowedDimensions in the Trimmy config to permit trimming it.";
            case CONFIG_ERROR:
                return "The Trimmy configuration could not be parsed, so no dimension can be trimmed "
                        + "safely. Fix the config file and run /trimmy reload.";
            default:
                return "Dimension '" + id + "' may be trimmed.";
        }
    }

    /** The reason as reported in machine-readable output, e.g. {@code denied by config}. */
    public static String reasonFor(final Decision decision) {
        return decision == null ? "unknown" : decision.description();
    }

    /** The denied dimension keys, normalized. */
    public Set<String> getDeniedKeys() {
        return Collections.unmodifiableSet(denied);
    }

    /** The allowed dimension keys, normalized. */
    public Set<String> getAllowedKeys() {
        return Collections.unmodifiableSet(allowed);
    }

    /** True when unrecognized dimensions are permitted. */
    public boolean isAllowUnknownDimensions() {
        return allowUnknown;
    }

    /** True when the config file could not be parsed and everything is refused. */
    public boolean isConfigBroken() {
        return configBroken;
    }

    /** The denied dimension ids exactly as configured, for display. */
    public List<String> getDeniedDimensions() {
        return new ArrayList<>(denied);
    }

    /** The allowed dimension ids exactly as configured, for display. */
    public List<String> getAllowedDimensions() {
        return new ArrayList<>(allowed);
    }
}
