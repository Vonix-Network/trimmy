package network.vonix.trimmy.trim;

/**
 * Chunk selection shape. Coordinates passed to {@link #isBounding(double, double)}
 * are block coordinates of the chunk centre.
 *
 * <p>For scanning performance a shape can also answer two conservative questions about a
 * whole region (a 512x512 block square): whether it can overlap the region at all, and
 * whether it fully contains the region. Both default to the safe answers, so custom
 * shapes keep working without changes; the built-in shapes override them so the scan can
 * skip a region entirely or skip the per-chunk test.
 */
@FunctionalInterface
public interface TrimShape {
    boolean isBounding(double x, double z);

    /**
     * True when the shape might overlap the axis-aligned block box. Returning true is
     * always safe (it only costs per-chunk tests); returning false lets the scan skip the
     * region without reading any chunk data.
     */
    default boolean mayIntersectBox(final double minX, final double minZ,
                                    final double maxX, final double maxZ) {
        return true;
    }

    /**
     * True when every point of the block box is inside the shape. Returning false is
     * always safe; returning true lets the scan treat all chunks identically.
     */
    default boolean containsBox(final double minX, final double minZ,
                                final double maxX, final double maxZ) {
        return false;
    }
}
