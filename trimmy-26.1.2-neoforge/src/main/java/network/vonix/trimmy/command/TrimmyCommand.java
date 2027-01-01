package network.vonix.trimmy.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.TrimmyConfig;
import network.vonix.trimmy.dimension.DimensionPolicy;
import network.vonix.trimmy.dimension.DimensionSelection;
import network.vonix.trimmy.platform.WorldTarget;
import network.vonix.trimmy.trim.ClaimIndex;
import network.vonix.trimmy.trim.InhabitedTimeFilter;
import network.vonix.trimmy.trim.TrimJob;
import network.vonix.trimmy.trim.TrimOptions;
import network.vonix.trimmy.trim.TrimResult;
import network.vonix.trimmy.trim.TrimShape;
import network.vonix.trimmy.trim.TrimShapes;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@code /trimmy} command tree. Server console/op only (permission level 4).
 *
 * <p>Syntax:
 * <pre>
 * /trimmy status
 * /trimmy trim &lt;dimension|all&gt; &lt;shape&gt; &lt;centerX&gt; &lt;centerZ&gt; &lt;radiusX&gt; &lt;radiusZ&gt; [outside|inside]
 *          [unclaimed] [&lt;maxTicks&gt;|inhabited=&lt;max&gt;|inhabited=&lt;min&gt;..&lt;max&gt;] [dry-run]
 * /trimmy confirm
 * /trimmy cancel
 * /trimmy reload
 * </pre>
 */
public final class TrimmyCommand {
    private static final long PROGRESS_INTERVAL_MILLIS = 10_000L;
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "trimmy-worker");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile PendingTrim pending;

    private TrimmyCommand() {
    }

    public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("trimmy")
                .requires(source -> {
                    if (!source.isPlayer()) {
                        return true;
                    }
                    return source.permissions() instanceof net.minecraft.server.permissions.LevelBasedPermissionSet perms
                            && perms.level().isEqualOrHigherThan(net.minecraft.server.permissions.PermissionLevel.byId(4));
                })
                .executes(context -> {
                    send(context.getSource(), "Trimmy " + TrimmyCore.VERSION + " — /trimmy status | trim <dimension|all> <shape> <cx> <cz> <rx> <rz> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run] | confirm | cancel | reload");
                    return 1;
                })
                .then(Commands.literal("status").executes(TrimmyCommand::status))
                .then(Commands.literal("reload").executes(TrimmyCommand::reload))
                .then(Commands.literal("cancel").executes(TrimmyCommand::cancel))
                .then(Commands.literal("confirm").executes(TrimmyCommand::confirm))
                .then(Commands.literal("trim")
                        .then(Commands.argument("args", StringArgumentType.greedyString())
                                .executes(TrimmyCommand::trim))));
    }

    private static int reload(final CommandContext<CommandSourceStack> context) {
        TrimmyCore.getConfig().reload();
        final TrimmyConfig config = TrimmyCore.getConfig();
        send(context.getSource(), "Configuration reloaded: inhabitedTimeTicks="
                + config.getInhabitedTimeTicks()
                + " confirmTimeoutSeconds=" + config.getConfirmTimeoutSeconds()
                + " deniedDimensions=" + config.getDeniedDimensions().size()
                + " allowedDimensions=" + config.getAllowedDimensions().size()
                + " allowUnknownDimensions=" + config.isAllowUnknownDimensions());
        if (config.isConfigBroken()) {
            send(context.getSource(), "WARNING: the configuration could not be parsed (" 
                    + config.getConfigError() + "). Every dimension is refused until the file is fixed.");
        }
        return 1;
    }

    private static int cancel(final CommandContext<CommandSourceStack> context) {
        pending = null;
        send(context.getSource(), "Pending trim cancelled.");
        return 1;
    }

    private static int status(final CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        if (!RUNNING.compareAndSet(false, true)) {
            send(source, "A trim is already running; try again when it finishes.");
            return 0;
        }
        final MinecraftServer server = source.getServer();
        final List<WorldTarget> targets = new ArrayList<>();
        final DimensionPolicy policy = TrimmyCore.getConfig().toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        for (final ServerLevel level : server.getAllLevels()) {
            final WorldTarget target = WorldTarget.of(server, level);
            targets.add(target);
            selection.accept(policy, target.getId());
        }
        final int threshold = TrimmyCore.getConfig().getInhabitedTimeTicks();
        WORKER.submit(() -> {
            try {
                sendAsync(server, source, "TRIMMY_STATUS worlds=" + targets.size() + " threshold_ticks=" + threshold
                        + " trimmable=" + selection.getAllowed().size()
                        + " skipped=" + selection.getSkipped().size());
                for (final WorldTarget target : targets) {
                    final DimensionPolicy.Decision decision = policy.decide(target.getId());
                    if (!decision.isAllowed()) {
                        sendAsync(server, source, "TRIMMY_SKIPPED_DIMENSION world=" + target.getId()
                                + " reason=" + decision.label()
                                + " detail=" + policy.describe(decision, target.getId()));
                        continue;
                    }
                    try {
                        final ClaimIndex claims = ClaimIndex.load(
                                target.getWorldDirectory(), target.getDimensionDirectory(), target.getId());
                        sendAsync(server, source, "TRIMMY_CLAIMS world=" + target.getId() + " "
                                + claims.providerSummary() + " total=" + claims.claimCount());
                        sendAsync(server, source, "World " + target.getId()
                                + ": threshold=" + threshold + " ticks, claims " + claims.providerSummary()
                                + ", region_dir=" + target.getRegionDirectory());
                    } catch (final IOException e) {
                        sendAsync(server, source, "TRIMMY_CLAIMS_ERROR world=" + target.getId() + " error=" + e.getMessage());
                    }
                }
                for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
                    sendAsync(server, source, "Skipped dimension " + skipped.getDimensionId() + ": "
                            + skipped.getReason());
                }
            } finally {
                RUNNING.set(false);
            }
        });
        return 1;
    }

    private static int trim(final CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String raw = StringArgumentType.getString(context, "args").trim();
        final String[] parts = raw.isEmpty() ? new String[0] : raw.split("\\s+");
        if (parts.length < 6) {
            send(source, "Usage: /trimmy trim <dimension|all> <shape> <centerX> <centerZ> <radiusX> <radiusZ> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run]");
            return 0;
        }
        final MinecraftServer server = source.getServer();
        final boolean allWorlds = "all".equalsIgnoreCase(parts[0]);
        final List<WorldTarget> candidates = new ArrayList<>();
        if (allWorlds) {
            for (final ServerLevel level : server.getAllLevels()) {
                candidates.add(WorldTarget.of(server, level));
            }
        } else {
            final ServerLevel level = findLevel(server, parts[0]);
            if (level == null) {
                final StringBuilder available = new StringBuilder();
                for (final ServerLevel candidate : server.getAllLevels()) {
                    if (available.length() > 0) {
                        available.append(", ");
                    }
                    available.append(candidate.dimension().identifier());
                }
                send(source, "Unknown dimension '" + parts[0] + "'. Available: " + available + ", all");
                return 0;
            }
            candidates.add(WorldTarget.of(server, level));
        }
        final String shapeName = parts[1].toLowerCase(Locale.ROOT);
        if (!"square".equals(shapeName) && !"circle".equals(shapeName)) {
            send(source, "Unknown shape '" + parts[1] + "' (supported: square, circle).");
            return 0;
        }
        final double centerX;
        final double centerZ;
        final double radiusX;
        final double radiusZ;
        try {
            centerX = Double.parseDouble(parts[2]);
            centerZ = Double.parseDouble(parts[3]);
            radiusX = Double.parseDouble(parts[4]);
            radiusZ = Double.parseDouble(parts[5]);
            if (radiusX < 0 || radiusZ < 0 || !Double.isFinite(centerX) || !Double.isFinite(centerZ)
                    || !Double.isFinite(radiusX) || !Double.isFinite(radiusZ)) {
                throw new NumberFormatException("invalid bounds");
            }
        } catch (final NumberFormatException e) {
            send(source, "Invalid coordinates/radius.");
            return 0;
        }
        final TrimOptions options;
        try {
            options = TrimOptions.parse(parts, 6, TrimmyCore.getConfig().getInhabitedTimeTicks());
        } catch (final IllegalArgumentException e) {
            send(source, "Invalid trim options near '" + e.getMessage() + "'. Use outside|inside, unclaimed, ticks, inhabited=N, inhabited=min..max, dry-run.");
            return 0;
        }
        if (allWorlds && !options.isDryRun()) {
            send(source, "'all' is only allowed with dry-run. Run real trims one dimension at a time.");
            return 0;
        }
        final DimensionPolicy policy = TrimmyCore.getConfig().toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        final List<WorldTarget> targets = new ArrayList<>();
        for (final WorldTarget candidate : candidates) {
            if (selection.accept(policy, candidate.getId())) {
                targets.add(candidate);
            }
        }
        for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
            send(source, skipped.getReason());
        }
        if (!selection.getSkipped().isEmpty()) {
            send(source, "TRIMMY_SKIPPED_DIMENSIONS count=" + selection.getSkipped().size()
                    + " skipped=" + selection.summary());
        }
        for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
            send(source, "TRIMMY_SKIPPED_DIMENSION world=" + skipped.getDimensionId()
                    + " reason=" + skipped.getLabel());
        }
        if (targets.isEmpty()) {
            send(source, "No dimension may be trimmed. " + (selection.getSkipped().isEmpty()
                    ? "No dimensions were selected."
                    : "All " + selection.getSkipped().size() + " selected dimension(s) were skipped."));
            send(source, "Nothing was deleted.");
            return 0;
        }
        if (allWorlds && targets.size() != candidates.size()) {
            send(source, "Continuing with " + targets.size() + " of " + candidates.size()
                    + " dimensions; the rest were skipped.");
        }
        final String targetLabel = allWorlds ? "all dimensions" : targets.get(0).getId();
        if (options.isDryRun()) {
            if (!RUNNING.compareAndSet(false, true)) {
                send(source, "A trim is already running; try again when it finishes.");
                return 0;
            }
            WORKER.submit(() -> runTrim(server, source, targets, shapeName, centerX, centerZ, radiusX, radiusZ,
                    options, true, selection));
            return 1;
        }
        if (RUNNING.get()) {
            send(source, "A trim is already running; try again when it finishes.");
            return 0;
        }
        pending = new PendingTrim(targets.get(0).getId(), shapeName, centerX, centerZ, radiusX, radiusZ,
                options, System.currentTimeMillis() + TrimmyCore.getConfig().getConfirmTimeoutSeconds() * 1000L);
        final int timeout = TrimmyCore.getConfig().getConfirmTimeoutSeconds();
        send(source, "Warning: Chunks in " + targetLabel + " " + shapeName + " centered at "
                + format(centerX) + ", " + format(centerZ) + " with radius " + format(radiusX) + " " + format(radiusZ)
                + " will be permanently deleted if they match the filter. Type '/trimmy confirm' within "
                + timeout + " seconds.");
        send(source, filterDescription(options.inhabitedFilter()));
        if (options.isUnboundedUnclaimed()) {
            send(source, "WARNING: unclaimed mode without an inhabited bound deletes EVERY unclaimed chunk in "
                    + "the selection, including long-inhabited player builds that were never claimed. "
                    + "Add 'inhabited=<ticks>' to bound the trim by inhabited time.");
        } else if (options.isUnclaimed()) {
            send(source, "Unclaimed mode: only chunks that no claim provider protects are eligible, "
                    + "bounded by a maximum inhabited time of " + options.inhabitedFilter().maxTicks() + " ticks.");
        }
        send(source, "Claim protection is active: Flan, Open Parties and Claims, FTB Chunks, ClaimChunk — claimed chunks are never deleted.");
        return 1;
    }

    private static int confirm(final CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final PendingTrim request = pending;
        if (request == null) {
            send(source, "No pending trim. Run /trimmy trim ... first.");
            return 0;
        }
        pending = null;
        if (System.currentTimeMillis() > request.expiresAt) {
            send(source, "Pending trim expired; run /trimmy trim ... again.");
            return 0;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            send(source, "A trim is already running; try again when it finishes.");
            return 0;
        }
        final MinecraftServer server = source.getServer();
        final ServerLevel level = findLevel(server, request.worldId);
        if (level == null) {
            RUNNING.set(false);
            send(source, "World '" + request.worldId + "' is no longer loaded.");
            return 0;
        }
        final DimensionPolicy policy = TrimmyCore.getConfig().toDimensionPolicy();
        final DimensionPolicy.Decision decision = policy.decide(request.worldId);
        if (!decision.isAllowed()) {
            RUNNING.set(false);
            send(source, policy.describe(decision, request.worldId));
            send(source, "TRIMMY_SKIPPED_DIMENSION world=" + request.worldId + " reason=" + decision.label());
            send(source, "Nothing was deleted.");
            return 0;
        }
        final List<WorldTarget> targets = List.of(WorldTarget.of(server, level));
        send(source, "Confirmed. Starting trim of " + request.worldId + "...");
        WORKER.submit(() -> runTrim(server, source, targets, request.shapeName, request.centerX, request.centerZ,
                request.radiusX, request.radiusZ, request.options, false, new DimensionSelection()));
        return 1;
    }

    private static void runTrim(final MinecraftServer server, final CommandSourceStack source,
                                final List<WorldTarget> targets, final String shapeName,
                                final double centerX, final double centerZ, final double radiusX, final double radiusZ,
                                final TrimOptions options, final boolean dryRun,
                                final DimensionSelection selection) {
        final long startAll = System.currentTimeMillis();
        long totalChunks = 0L;
        long totalEstimated = 0L;
        long totalReclaimable = 0L;
        long totalKept = 0L;
        long totalSkipped = 0L;
        long totalSkippedRegions = 0L;
        long totalUnclaimedEligible = 0L;
        int scannedWorlds = 0;
        try {
            final TrimShape shape = TrimShapes.of(shapeName, centerX, centerZ, radiusX, radiusZ);
            for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
                sendAsync(server, source, "TRIMMY_SKIPPED_DIMENSION world=" + skipped.getDimensionId()
                        + " reason=" + skipped.getLabel());
            }
            for (final WorldTarget target : targets) {
                sendAsync(server, source, dryRun
                        ? "Dry run for " + target.getId() + " (" + shapeName + " " + format(centerX) + ", " + format(centerZ)
                        + " radius " + format(radiusX) + " " + format(radiusZ) + ")..."
                        : "Starting trim of " + target.getId() + "...");
                final ClaimIndex claims;
                try {
                    claims = ClaimIndex.load(target.getWorldDirectory(), target.getDimensionDirectory(), target.getId());
                } catch (final IOException e) {
                    sendAsync(server, source, "Could not read claim data: " + e.getMessage() + ". Aborting trim; nothing was deleted.");
                    return;
                }
                sendAsync(server, source, "TRIMMY_CLAIMS world=" + target.getId() + " " + claims.providerSummary()
                        + " total=" + claims.claimCount());
                final TrimJob job = new TrimJob(
                        target.getRegionDirectory(),
                        target.getPoiDirectory(),
                        target.getEntitiesDirectory(),
                        shape,
                        options.isInside(),
                        options.isInhabitedBounded() ? options.inhabitedFilter() : null,
                        claims,
                        dryRun,
                        options.isUnclaimed());
                final long[] lastUpdate = {System.currentTimeMillis()};
                final TrimResult result = job.run((done, total) -> {
                    final long now = System.currentTimeMillis();
                    if (now - lastUpdate[0] >= PROGRESS_INTERVAL_MILLIS || done == total) {
                        lastUpdate[0] = now;
                        final String percent = total == 0 ? "100.00" : String.format(Locale.ROOT, "%.2f", 100.0 * done / total);
                        sendAsync(server, source, (dryRun ? "Dry-run progress" : "Trim progress") + " "
                                + target.getId() + ": " + done + "/" + total + " regions (" + percent + "%)");
                    }
                });
                if (!dryRun) {
                    target.reloadChunkStorage();
                }
                final long maxTicks = options.effectiveMaxTicks();
                final String bound = options.isInhabitedBounded() ? String.valueOf(maxTicks) : "none";
                if (dryRun) {
                    sendAsync(server, source, String.format(Locale.ROOT,
                            "Dry run for %s: would delete %d chunks (%d bytes estimated, %d bytes immediately reclaimable) "
                                    + "from %d regions; kept_inhabited=%d skipped_claimed=%d unclaimed_eligible=%d "
                                    + "skipped_regions=%d whole_regions=%d threshold_ticks=%d elapsed_s=%.3f",
                            target.getId(), result.getChunksDeleted(), result.getEstimatedBytes(),
                            result.getReclaimableBytes(), result.getRegionsScanned(), result.getKeptInhabited(),
                            result.getSkippedClaimed(), result.getUnclaimedEligible(),
                            result.getSkippedRegions(), result.getWholeRegions(),
                            maxTicks, result.getElapsedMillis() / 1000.0));
                    sendAsync(server, source, "TRIMMY_SCAN world=" + target.getId()
                            + " chunks=" + result.getChunksDeleted()
                            + " estimated_bytes=" + result.getEstimatedBytes()
                            + " reclaimable_bytes=" + result.getReclaimableBytes()
                            + " regions_scanned=" + result.getRegionsScanned()
                            + " whole_regions=" + result.getWholeRegions()
                            + " kept_inhabited=" + result.getKeptInhabited()
                            + " skipped_claimed=" + result.getSkippedClaimed()
                            + " unclaimed_eligible=" + result.getUnclaimedEligible()
                            + " skipped_regions=" + result.getSkippedRegions()
                            + " threshold_ticks=" + maxTicks
                            + " mode=" + options.modeName()
                            + " inhabited_bound=" + bound
                            + " elapsed_s=" + String.format(Locale.ROOT, "%.3f", result.getElapsedMillis() / 1000.0));
                } else {
                    sendAsync(server, source, String.format(Locale.ROOT, "Deleted %d chunks from %s in %.3f seconds.",
                            result.getChunksDeleted(), target.getId(), result.getElapsedMillis() / 1000.0));
                    sendAsync(server, source, "TRIMMY_RESULT world=" + target.getId()
                            + " deleted_chunks=" + result.getChunksDeleted()
                            + " estimated_bytes=" + result.getEstimatedBytes()
                            + " reclaimable_bytes=" + result.getReclaimableBytes()
                            + " regions_scanned=" + result.getRegionsScanned()
                            + " whole_regions=" + result.getWholeRegions()
                            + " kept_inhabited=" + result.getKeptInhabited()
                            + " skipped_claimed=" + result.getSkippedClaimed()
                            + " unclaimed_eligible=" + result.getUnclaimedEligible()
                            + " skipped_regions=" + result.getSkippedRegions()
                            + " threshold_ticks=" + maxTicks
                            + " mode=" + options.modeName()
                            + " inhabited_bound=" + bound
                            + " elapsed_s=" + String.format(Locale.ROOT, "%.3f", result.getElapsedMillis() / 1000.0));
                }
                totalChunks += result.getChunksDeleted();
                totalEstimated += result.getEstimatedBytes();
                totalReclaimable += result.getReclaimableBytes();
                totalKept += result.getKeptInhabited();
                totalSkipped += result.getSkippedClaimed();
                totalSkippedRegions += result.getSkippedRegions();
                totalUnclaimedEligible += result.getUnclaimedEligible();
                scannedWorlds++;
            }
            if (dryRun && targets.size() > 1) {
                sendAsync(server, source, "TRIMMY_SCAN_TOTAL dimensions=" + scannedWorlds
                        + " chunks=" + totalChunks
                        + " estimated_bytes=" + totalEstimated
                        + " reclaimable_bytes=" + totalReclaimable
                        + " kept_inhabited=" + totalKept
                        + " skipped_claimed=" + totalSkipped
                        + " unclaimed_eligible=" + totalUnclaimedEligible
                        + " skipped_regions=" + totalSkippedRegions
                        + " threshold_ticks=" + options.effectiveMaxTicks()
                        + " mode=" + options.modeName()
                        + " inhabited_bound=" + (options.isInhabitedBounded()
                                ? String.valueOf(options.effectiveMaxTicks()) : "none")
                        + " elapsed_s=" + String.format(Locale.ROOT, "%.3f", (System.currentTimeMillis() - startAll) / 1000.0));
            }
            if (!dryRun) {
                sendAsync(server, source, "Trim finished. Restart the server when ready; if autosave was disabled, restart re-enables it.");
            }
        } finally {
            RUNNING.set(false);
        }
    }

    private static ServerLevel findLevel(final MinecraftServer server, final String token) {
        if (token == null) {
            return null;
        }
        for (final ServerLevel level : server.getAllLevels()) {
            final String id = level.dimension().identifier().toString();
            if (id.equals(token) || id.endsWith(":" + token)) {
                return level;
            }
        }
        return null;
    }

    private static String filterDescription(final InhabitedTimeFilter filter) {
        if (filter.minTicks() <= 0) {
            return "Filtering chunks by a maximum inhabited time of " + filter.maxTicks()
                    + " ticks. Chunks with more inhabited time are kept.";
        }
        return "Filtering chunks by inhabited time between " + filter.minTicks() + " and " + filter.maxTicks()
                + " ticks. Chunks outside this range are kept.";
    }

    private static String format(final double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    private static void send(final CommandSourceStack source, final String message) {
        source.sendSuccess(() -> Component.literal("[Trimmy] " + message), true);
    }

    private static void sendAsync(final MinecraftServer server, final CommandSourceStack source, final String message) {
        server.execute(() -> send(source, message));
    }

    private static final class PendingTrim {
        final String worldId;
        final String shapeName;
        final double centerX;
        final double centerZ;
        final double radiusX;
        final double radiusZ;
        final TrimOptions options;
        final long expiresAt;

        PendingTrim(final String worldId, final String shapeName, final double centerX, final double centerZ,
                    final double radiusX, final double radiusZ, final TrimOptions options, final long expiresAt) {
            this.worldId = worldId;
            this.shapeName = shapeName;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.radiusX = radiusX;
            this.radiusZ = radiusZ;
            this.options = options;
            this.expiresAt = expiresAt;
        }
    }
}
