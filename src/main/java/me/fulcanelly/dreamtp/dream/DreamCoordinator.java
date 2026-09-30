package me.fulcanelly.dreamtp.dream;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.end.DreamEndCondition;
import me.fulcanelly.dreamtp.dream.exit.DreamExitStrategy;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionContext;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionResult;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionStrategy;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.teleport.TeleportOutcome;
import me.fulcanelly.dreamtp.teleport.TeleportSequence;
import me.fulcanelly.dreamtp.teleport.TeleportStrategy;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Entry point for everything Dream-related that listeners and jobs need: starting a player's
 * dream, moving them to the next showcase point, and ending it.
 *
 * Each "next point" request runs the same flow: an independent end condition (e.g. playtime)
 * ends the dream; otherwise the selection strategy picks a point, and {@code EXHAUSTED} from it
 * is itself the natural completion. Ending runs the configured exit strategy.
 *
 * Live sessions are kept in memory, so {@link #isActive} is safe on hot paths; the repository
 * is only written for durability and read once by {@link #restoreActiveSessions()}.
 *
 * Callers (join listener, periodic job) are expected to catch {@link SQLException} the same
 * way existing commands in tg-bridge-boundary-guard / trust-me-bro do at the Bukkit-event
 * boundary - this class does not swallow it itself.
 */
@RequiredArgsConstructor
public final class DreamCoordinator {

    private final DreamSessionRepository sessions;
    private final ShowcasePointRepository points;
    private final PointVisitRepository visits;
    private final PointSelectionStrategy selection;
    private final List<DreamEndCondition> endConditions;
    private final DreamExitStrategy exit;
    private final TeleportStrategy teleport;
    private final Server server;
    private final Logger logger;

    private final Map<UUID, DreamSession> activeSessions = new ConcurrentHashMap<>();

    /** Rebuilds in-memory state from sessions persisted as active before a restart. */
    public void restoreActiveSessions() throws SQLException {
        for (DreamSession session : sessions.findAllActive()) {
            activeSessions.put(session.getPlayerId(), session);
        }
    }

    public boolean isActive(Player player) {
        return activeSessions.containsKey(player.getUniqueId());
    }

    /** Starts a session (capturing return position) if one isn't already active, then moves to the next point. */
    public void beginOrContinue(Player player) throws SQLException {
        UUID playerId = player.getUniqueId();
        DreamSession session = activeSessions.get(playerId);
        if (session == null) {
            OriginalPosition original = capture(player.getLocation());
            sessions.start(playerId, original);
            session = new DreamSession(playerId, original);
            activeSessions.put(playerId, session);
        }
        nextPoint(player, session);
    }

    private void nextPoint(Player player, DreamSession session) throws SQLException {
        DreamContext context = new DreamContext(player, session);
        if (endConditions.stream().anyMatch(condition -> condition.shouldEnd(context))) {
            endSession(player);
            return;
        }

        PointSelectionResult result = selection.select(new PointSelectionContext(
                points.findAll(), visits.visitCountsFor(player.getUniqueId()).keySet(), session.getLastPointId()));
        if (result.isExhausted()) {
            endSession(player);
            return;
        }

        ShowcasePoint point = result.point();
        World world = server.getWorld(point.getWorld());
        if (world == null) {
            logger.warning("DreamTP point \"" + point.getKey() + "\" is in unloaded/missing world "
                    + point.getWorld() + "; skipping it");
            return;
        }

        // One sequence per player: a newer transition replaces an older pending one.
        session.cancelTeleport();
        TeleportSequence sequence = teleport.teleport(
                player, toLocation(point, world), outcome -> onTeleportFinished(session, point, outcome));
        if (sequence.isActive()) {
            session.setTeleport(sequence);
        }
    }

    // Progress is committed only once the player actually reached the point.
    private void onTeleportFinished(DreamSession session, ShowcasePoint point, TeleportOutcome outcome) {
        if (outcome != TeleportOutcome.ARRIVED) {
            return;
        }
        try {
            session.setLastPointId(point.getId());
            visits.recordVisit(session.getPlayerId(), point.getId());
        } catch (SQLException e) {
            logger.warning("DreamTP failed to record visit of \"" + point.getKey() + "\": " + e.getMessage());
        }
    }

    /** Ends the dream: cancels any pending teleport, runs the exit strategy, and persists the end. */
    public void endSession(Player player) throws SQLException {
        UUID playerId = player.getUniqueId();
        DreamSession session = activeSessions.remove(playerId);
        if (session == null) {
            return;
        }
        session.cancelTeleport();
        exit.finish(new DreamContext(player, session));
        sessions.end(playerId);
    }

    private OriginalPosition capture(Location location) {
        return new OriginalPosition(
                location.getWorld().getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch());
    }

    private Location toLocation(ShowcasePoint point, World world) {
        return new Location(world, point.getX(), point.getY(), point.getZ(), point.getYaw(), point.getPitch());
    }
}
