package network.vonix.trimmy.trim;

/**
 * Read-only chunk claim lookup used by trim. Implementations must never report a claimed
 * chunk as unclaimed; trim skips every claimed chunk regardless of inhabited time.
 */
public interface ChunkClaims {
    boolean isClaimed(int chunkX, int chunkZ);

    default String providerName() {
        return "custom";
    }

    /** Number of claim records/positions loaded from this provider (0 when absent). */
    default int claimCount() {
        return 0;
    }
}
