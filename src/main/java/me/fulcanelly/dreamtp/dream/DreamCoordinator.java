package me.fulcanelly.dreamtp.dream;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ExitSettings;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.selection.ShowcasePointSelector;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.teleport.TeleportOutcome;
import me.fulcanelly.dreamtp.teleport.TeleportSequence;
import me.fulcanelly.dreamtp.teleport.TeleportStrategy;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Entry point for everything Dream-related that listeners and jobs need: starting a player's
 * dream, hopping them to the next showcase point, and ending it (with a chance of sending them
 * back to where they actually were).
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
    private final ShowcasePointSelector selector;
    private final TeleportStrategy teleport;
    private final ExitSettings exit;
    private final Logger logger;
    private final Random random = new Random();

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

    /** Starts a session (capturing return position) if one isn't already active, then hops. */
    public void beginOrContinue(Player player) throws SQLException {
        UUID playerId = player.getUniqueId();
        DreamSession session = activeSessions.get(playerId);
        if (session == null) {
            OriginalPosition original = capture(player.getLocation());
            sessions.start(playerId, original);
            session = new DreamSession(playerId, original);
            activeSessions.put(playerId, session);
        }
        teleportToNextPoint(player, session);
    }

    private void teleportToNextPoint(Player player, DreamSession session) throws SQLException {
        List<ShowcasePoint> allPoints = points.findAll();
        if (allPoints.isEmpty()) {
            // TODO(open question, see open-questions.md#no-points-registered): decide
            // whether to end the session quietly here or just skip this tick and retry
            // on the next scheduled hop/interval.
            return;
        }

        UUID playerId = player.getUniqueId();
        Map<Long, Integer> visitCounts = visits.visitCountsFor(playerId);

        Optional<ShowcasePoint> chosen = selector.select(allPoints, visitCounts, session.getLastPointId());
        if (chosen.isEmpty()) {
            return;
        }

        ShowcasePoint point = chosen.get();
        World world = Bukkit.getWorld(point.getWorld());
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

    /**
     * Ends the dream: with {@code return.chance} probability, teleports the player back to
     * where they actually were; otherwise leaves them at the last showcase point.
     *
     * TODO(open question, see open-questions.md#interrupt-vs-natural-end): called the same
     * way whether the session ended because the player aged out of eligibility or because
     * an interaction was punished - the caveman doc's punishment flow ("teleport back OR
     * another showcase point") reads as a per-incident choice, not a session-ending one.
     * If that's right, the interaction guard should call a different, session-preserving
     * path instead of this method.
     */
    public void endSession(Player player) throws SQLException {
        UUID playerId = player.getUniqueId();
        DreamSession session = activeSessions.remove(playerId);
        if (session == null) {
            return;
        }
        session.cancelTeleport();
        if (exit.mode() == ExitSettings.Mode.RETURN_ORIGIN && random.nextDouble() < exit.returnChance()) {
            player.teleport(toLocation(session.getOriginal()));
        }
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

    private Location toLocation(OriginalPosition position) {
        World world = Bukkit.getWorld(position.getWorld());
        return new Location(
                world, position.getX(), position.getY(), position.getZ(), position.getYaw(), position.getPitch());
    }
}
