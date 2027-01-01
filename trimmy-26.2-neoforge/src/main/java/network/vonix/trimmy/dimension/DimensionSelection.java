package network.vonix.trimmy.dimension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The outcome of a dimension preflight: which dimensions may be trimmed and which
 * were skipped, with the reason for every skip.
 *
 * <p>Used by the command layer so the Minecraft lanes and the Paper plugin report
 * skipped dimensions identically.
 */
public final class DimensionSelection {

    /** One skipped dimension and the reason it was skipped. */
    public static final class Skipped {
        private final String dimensionId;
        private final DimensionPolicy.Decision decision;
        private final String reason;

        Skipped(final String dimensionId, final DimensionPolicy.Decision decision, final String reason) {
            this.dimensionId = dimensionId;
            this.decision = decision;
            this.reason = reason;
        }

        /** The canonical dimension id that was skipped. */
        public String getDimensionId() {
            return dimensionId;
        }

        /** The decision that caused the skip. */
        public DimensionPolicy.Decision getDecision() {
            return decision;
        }

        /** A human readable explanation of the skip. */
        public String getReason() {
            return reason;
        }

        /** Machine friendly label, e.g. {@code denied_by_config}. */
        public String getLabel() {
            return decision.label();
        }
    }

    private final List<String> allowed = new ArrayList<>();
    private final List<Skipped> skipped = new ArrayList<>();

    /**
     * Runs the policy for one dimension.
     *
     * @return true when the dimension may be trimmed; false when it was skipped
     */
    public boolean accept(final DimensionPolicy policy, final String dimensionId) {
        final DimensionPolicy.Decision decision = policy.decide(dimensionId);
        if (decision.isAllowed()) {
            allowed.add(dimensionId);
            return true;
        }
        skipped.add(new Skipped(dimensionId, decision, policy.describe(decision, dimensionId)));
        return false;
    }

    /** The dimension ids that may be trimmed, in the order they were offered. */
    public List<String> getAllowed() {
        return Collections.unmodifiableList(allowed);
    }

    /** The skipped dimensions, in the order they were offered. */
    public List<Skipped> getSkipped() {
        return Collections.unmodifiableList(skipped);
    }

    /** True when at least one dimension was skipped. */
    public boolean hasSkipped() {
        return !skipped.isEmpty();
    }

    /** True when no dimension may be trimmed. */
    public boolean isEmpty() {
        return allowed.isEmpty();
    }

    /** A one-line summary such as {@code 2 skipped (denied_by_config, personal_dimension)}. */
    public String summary() {
        if (skipped.isEmpty()) {
            return "none skipped";
        }
        final StringBuilder builder = new StringBuilder();
        builder.append(skipped.size()).append(" skipped (");
        for (int i = 0; i < skipped.size(); ++i) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(skipped.get(i).getLabel());
        }
        builder.append(')');
        return builder.toString();
    }
}
