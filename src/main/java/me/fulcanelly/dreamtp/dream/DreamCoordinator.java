package me.fulcanelly.dreamtp.dream;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.finish.condition.DreamEndCondition;
import me.fulcanelly.dreamtp.dream.finish.action.DreamExitAction;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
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
 * is itself the natural completion. Ending runs the configured exit action.
 *
 * Timers and countdowns are {@link DreamSchedule}'s: every successful arrival starts a fresh interval,
 * and any new transition (timer due, or an interaction via {@link #interrupt}) cancels the old one first.
 *
 * Live sessions are kept in memory, so {@link #isActive} is safe on hot paths; the repository is
 * only written for durability and read when a player (re)joins. A dream becomes durable only once its
 * first teleport arrived; quitting drops the live state (timers, hops) but keeps the durable dream and
 * visits, and rejoining rebuilds fresh live state from them - never an old partial countdown or hop.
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
    private final DreamExitAction exit;
    private final TeleportStrategy teleport;
    private final DreamSchedule schedule;
    private final Server server;
    private final Logger logger;

    private final Map<UUID, DreamSession> activeSessions = new ConcurrentHashMap<>();

    public boolean isActive(Player player) {
        return activeSessions.containsKey(player.getUniqueId());
    }

    /** Whether this player left a dream unfinished (durable), e.g. by quitting - it should resume on rejoin. */
    public boolean hasSavedDream(Player player) throws SQLException {
        return activeSessions.containsKey(player.getUniqueId()) || sessions.findActive(player.getUniqueId()).isPresent();
    }

    /**
     * Resumes the player's saved dream or starts a new one (capturing the return position), then moves
     * to the next point. A new dream is not persisted until that first teleport arrives.
     */
    public void beginOrContinue(Player player) throws SQLException {
        UUID playerId = player.getUniqueId();
        DreamSession session = activeSessions.get(playerId);
        if (session == null) {
            session = sessions.findActive(playerId)
                    .orElseGet(() -> new DreamSession(playerId, capture(player.getLocation())));
            activeSessions.put(playerId, session);
        }
        nextPoint(player, session);
    }

    /** The player left: drop live state (timers, pending hops); the durable dream and visits stay. */
    public void onQuit(Player player) {
        schedule.cancel(player);
        DreamSession session = activeSessions.remove(player.getUniqueId());
        if (session != null) {
            session.cancelTeleport();
        }
    }

    /** Plugin disabling: cancel every pending hop and forget live state; durable dreams stay. */
    public void shutdown() {
        activeSessions.values().forEach(DreamSession::cancelTeleport);
        activeSessions.clear();
    }

    /**
     * An interaction-triggered transition: skips any timer/countdown and moves the player on next tick.
     * Returns false if the player has no dream or one such transition is already queued.
     */
    public boolean interrupt(Player player) {
        return isActive(player) && schedule.triggerNow(player, () -> nextPointLogged(player));
    }

    private void nextPointLogged(Player player) {
        DreamSession session = activeSessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        try {
            nextPoint(player, session);
        } catch (SQLException e) {
            logger.warning("DreamTP failed to move " + player.getName() + " on: " + e.getMessage());
        }
    }

    private void nextPoint(Player player, DreamSession session) throws SQLException {
        // A newer transition replaces any pending timer/countdown for this player.
        schedule.cancel(player);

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
            transitionFailed(player, session);
            return;
        }

        // One sequence per player: a newer transition replaces an older pending one.
        session.cancelTeleport();
        TeleportSequence sequence = teleport.teleport(
                player, toLocation(point, world), outcome -> onTeleportFinished(player, session, point, outcome));
        if (sequence.isActive()) {
            session.setTeleport(sequence);
        }
    }

    // Progress (the durable dream, the visit, the last point) is committed only once the player
    // actually reached the point; a failure leaves the previous stable state untouched.
    private void onTeleportFinished(
            Player player, DreamSession session, ShowcasePoint point, TeleportOutcome outcome) {
        if (activeSessions.get(session.getPlayerId()) != session) {
            return;     // the dream ended or the player left while this was in flight
        }
        if (outcome != TeleportOutcome.ARRIVED) {
            transitionFailed(player, session);
            return;
        }

        try {
            if (!session.isCommitted()) {
                sessions.start(session.getPlayerId(), session.getOriginal());
                session.markCommitted();
            }
            visits.recordVisit(session.getPlayerId(), point.getId());
            session.setLastPointId(point.getId());
        } catch (SQLException e) {
            logger.warning("DreamTP failed to save progress for " + player.getName() + ": " + e.getMessage());
        }
        if (player.isOnline()) {
            schedule.reset(player, () -> nextPointLogged(player));
        }
    }

    // A transition that did not end in an arrival. A brand-new dream is dropped (nothing was persisted,
    // so nothing can get stuck); an established one keeps its progress and retries after a fresh interval.
    private void transitionFailed(Player player, DreamSession session) {
        if (!session.isCommitted()) {
            activeSessions.remove(session.getPlayerId(), session);
            session.cancelTeleport();
            schedule.cancel(player);
        } else if (player.isOnline()) {
            schedule.reset(player, () -> nextPointLogged(player));
        }
    }

    /**
     * Ends the dream: cancels any pending teleport, and (if the player ever arrived anywhere) runs the
     * exit action and persists the end. A dream that never arrived has nothing to exit from or persist.
     */
    public void endSession(Player player) throws SQLException {
        UUID playerId = player.getUniqueId();
        DreamSession session = activeSessions.remove(playerId);
        if (session == null) {
            return;
        }
        schedule.cancel(player);
        session.cancelTeleport();
        if (session.isCommitted()) {
            exit.finish(new DreamContext(player, session));
            sessions.end(playerId);
        }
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
