package me.fulcanelly.dreamtp.services.teleport;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig;
import me.fulcanelly.dreamtp.database.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.database.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.database.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.domain.OriginalPosition;
import me.fulcanelly.dreamtp.domain.ShowcasePoint;
import me.fulcanelly.dreamtp.services.selection.ShowcasePointSelector;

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

/**
 * Orchestrates one player's dream: starting it, hopping them to the next showcase point,
 * and ending it (with a chance of sending them back to where they actually were).
 *
 * Callers (join listener, periodic job, interaction guard) are expected to catch
 * {@link SQLException} the same way existing commands in tg-bridge-boundary-guard /
 * trust-me-bro do at the Bukkit-event boundary - this class does not swallow it itself.
 */
@RequiredArgsConstructor
public final class DreamSessionService {

    private final DreamSessionRepository sessions;
    private final ShowcasePointRepository points;
    private final PointVisitRepository visits;
    private final ShowcasePointSelector selector;
    private final DreamHopSequencer hopSequencer;
    private final DreamTpConfig config;
    private final Random random = new Random();

    // In-memory only: which point a player was just sent to, so the very next pick
    // doesn't repeat it. Session-scoped visit counts (for the selector's weighting)
    // live in PointVisitRepository instead - this map only prevents an immediate repeat.
    private final Map<UUID, Long> lastPointIdByPlayer = new ConcurrentHashMap<>();

    public boolean isActive(Player player) throws SQLException {
        return sessions.isActive(player.getUniqueId());
    }

    /** Starts a session (capturing return position) if one isn't already active, then hops. */
    public void beginOrContinue(Player player) throws SQLException {
        UUID playerId = player.getUniqueId();
        if (!sessions.isActive(playerId)) {
            sessions.start(playerId, capture(player.getLocation()));
        }
        teleportToNextPoint(player);
    }

    private void teleportToNextPoint(Player player) throws SQLException {
        List<ShowcasePoint> allPoints = points.findAll();
        if (allPoints.isEmpty()) {
            // TODO(open question, see open-questions.md#no-points-registered): decide
            // whether to end the session quietly here or just skip this tick and retry
            // on the next scheduled hop/interval.
            return;
        }

        UUID playerId = player.getUniqueId();
        Map<Long, Integer> visitCounts = visits.visitCountsFor(playerId);
        Long lastPointId = lastPointIdByPlayer.get(playerId);

        Optional<ShowcasePoint> chosen = selector.select(allPoints, visitCounts, lastPointId);
        chosen.ifPresent(point -> {
            lastPointIdByPlayer.put(playerId, point.getId());
            hopSequencer.teleport(player, toLocation(point));
        });
        if (chosen.isPresent()) {
            visits.recordVisit(playerId, chosen.get().getId());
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
        if (random.nextDouble() < config.returnChance()) {
            sessions.findOriginal(playerId).ifPresent(original -> player.teleport(toLocation(original)));
        }
        sessions.end(playerId);
        lastPointIdByPlayer.remove(playerId);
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

    private Location toLocation(ShowcasePoint point) {
        World world = Bukkit.getWorld(point.getWorld());
        return new Location(world, point.getX(), point.getY(), point.getZ(), point.getYaw(), point.getPitch());
    }

    private Location toLocation(OriginalPosition position) {
        World world = Bukkit.getWorld(position.getWorld());
        return new Location(
                world, position.getX(), position.getY(), position.getZ(), position.getYaw(), position.getPitch());
    }
}
