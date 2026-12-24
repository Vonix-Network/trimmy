package network.vonix.trimmy.trim;

/**
 * Chunk selection shape. Coordinates passed to {@link #isBounding(double, double)}
 * are block coordinates of the chunk centre.
 */
@FunctionalInterface
public interface TrimShape {
    boolean isBounding(double x, double z);
}
