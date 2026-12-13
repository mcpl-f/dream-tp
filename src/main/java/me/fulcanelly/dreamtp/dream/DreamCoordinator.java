package me.fulcanelly.dreamtp.dream;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.dream.eligibility.PlayerEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.finish.condition.DreamEndCondition;
import me.fulcanelly.dreamtp.dream.finish.condition.VisitLimitEndCondition;
import me.fulcanelly.dreamtp.dream.finish.action.DreamExitAction;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.model.PointVisit;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;
import me.fulcanelly.dreamtp.dream.model.VisitReason;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.NewcomerWaveRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionContext;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionResult;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWave;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.teleport.TeleportOutcome;
import me.fulcanelly.dreamtp.teleport.TeleportSequence;
import me.fulcanelly.dreamtp.teleport.TeleportStrategy;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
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
 * Newcomer waves ({@link NewcomerWaves}) replace the single long dream: a wave is a short dream that
 * ends after its configured visits and is then stored as completed. Once it is over, the player waits
 * (playing normally) until the next not completed wave is due by playtime. Every chat line of such a dream
 * carries its {@link VisitProgress}; so does every other dream when {@code finish.mode} has a global
 * {@code max-visits} (see {@link VisitLimitEndCondition}).
 *
 * With shared dreams ({@link SharedDreams}) a dream's first teleport joins another sleeping player, and a trigger
 * or timer transition may join one or move every sleeper together; each player's dream, visits and end stay
 * their own. A player's first teleport after (re)starting a dream is an entry, which never moves the sleepers.
 *
 * Callers (join listener, periodic job) are expected to catch and log {@link SQLException} at the
 * Bukkit-event boundary - this class does not swallow it itself.
 */
@RequiredArgsConstructor
public final class DreamCoordinator {

    private final DreamSessionRepository sessions;
    private final ShowcasePointRepository points;
    private final PointVisitRepository visits;
    private final NewcomerWaveRepository completedWaves;
    private final NewcomerWaves waves;
    private final List<PlayerEligibilityStrategy> eligibility;
    private final PointSelectionStrategy selection;
    private final SharedDreams shared;
    private final List<DreamEndCondition> endConditions;
    private final VisitLimitEndCondition visitLimit;
    private final DreamExitAction exit;
    private final TeleportStrategy teleport;
    private final DreamSchedule schedule;
    private final Server server;
    private final Logger logger;

    private final Map<UUID, DreamSession> activeSessions = new ConcurrentHashMap<>();

    /** Where a transition sends a player: the point that counts as visited, and the spot they are teleported to. */
    private record Destination(ShowcasePoint point, Location location) {}

    public boolean isActive(Player player) {
        return activeSessions.containsKey(player.getUniqueId());
    }

    /**
     * A joining player carries on with the dream they left unfinished (it resumes even if they would no longer
     * qualify) - nothing is teleported, the regular timer starts; otherwise they wait for the next newcomer wave,
     * if any is left; otherwise they count down to a new dream if any join-time eligibility
     * ({@code first-join}, {@code playtime}) holds.
     */
    public void onJoin(Player player) {
        Optional<DreamSession> saved = savedDream(player);
        if (saved.isPresent()) {
            resume(player, saved.get());
        } else if (waves.isEnabled() && awaitNextWaveLogged(player)) {
            return;
        } else if (eligibility.stream().anyMatch(strategy -> strategy.isEligible(player))) {
            schedule.initialCountdown(player, VisitProgress.none(), () -> beginLogged(player, null));
        }
    }

    /** The bed-bounce ritual's entry: {@link #beginManual(Player, VisitReason)} labelled {@code MANUAL_ENTRY_BED}. */
    public boolean beginManual(Player player) {
        return beginManual(player, VisitReason.MANUAL_ENTRY_BED);
    }

    /**
     * A manual entry (the bed-bounce ritual, an admin's {@code /dream start}): starts a plain dream at once - on the
     * next tick, without the countdown - which is never a newcomer wave. {@code entry} says who asked for it and is
     * stored with the dream's first visit. Ignored while the player already has a dream, running or saved. It
     * replaces whatever the player was waiting for (a join countdown, the wait for a wave). Returns whether the
     * entry was accepted.
     */
    public boolean beginManual(Player player, VisitReason entry) {
        return savedDream(player).isEmpty() && schedule.triggerNow(player, () -> beginLogged(player, entry));
    }

    /**
     * A voluntary exit (the bed-bounce ritual again, during a dream): ends the player's dream on the next tick like
     * any other end - exit action, durable end, a newcomer wave stored as completed. Ignored without a live dream.
     */
    public void leave(Player player) {
        if (isActive(player)) {
            schedule.triggerNow(player, () -> endLogged(player));
        }
    }

    private void endLogged(Player player) {
        try {
            endSession(player);
        } catch (SQLException e) {
            logger.warning("DreamTP failed to end the dream of " + player.getName() + ": " + e.getMessage());
        }
    }

    // A failed lookup counts as "no saved dream": the player is then judged by eligibility alone.
    private Optional<DreamSession> savedDream(Player player) {
        DreamSession live = activeSessions.get(player.getUniqueId());
        if (live != null) {
            return Optional.of(live);
        }
        try {
            return sessions.findActive(player.getUniqueId());
        } catch (SQLException e) {
            logger.warning("DreamTP could not check " + player.getName() + "'s saved dream: " + e.getMessage());
            return Optional.empty();
        }
    }

    // manualEntry: see begin.
    private void beginLogged(Player player, VisitReason manualEntry) {
        try {
            begin(player, manualEntry);
        } catch (SQLException e) {
            logger.warning("DreamTP failed to start a session for " + player.getName() + ": " + e.getMessage());
        }
    }

    /**
     * Starts a new dream now (capturing the return position) and moves to its first point; a live dream is moved
     * on, and a saved one is resumed (which teleports nothing). A new dream is not persisted until that first
     * teleport arrives. With newcomer waves, a new dream is the first due wave not completed yet - and none is
     * started if no wave is due.
     */
    public void beginOrContinue(Player player) throws SQLException {
        begin(player, null);
    }

    // manualEntry is why a manual entry began (see beginManual); null when the dream starts by itself (join, newcomer wave).
    private void begin(Player player, VisitReason manualEntry) throws SQLException {
        UUID playerId = player.getUniqueId();
        DreamSession session = activeSessions.get(playerId);
        VisitReason cause = VisitReason.TIMER;      // an already live dream is simply moved on
        if (session == null) {
            Optional<DreamSession> saved = sessions.findActive(playerId);
            if (saved.isPresent()) {
                resume(player, saved.get());
                return;
            }
            session = startNew(player, manualEntry != null);
            if (session == null) {
                return;
            }
            cause = entryReason(session, manualEntry);
            activeSessions.put(playerId, session);
        }
        nextPoint(player, session, cause);
    }

    /**
     * The player is back in a dream they left unfinished: it carries on where it was. Nothing is teleported - the
     * regular interval and countdown start, as after an arrival. The dream's last point (read from its visits) makes
     * them a sleeper others can join at once, and their first transition is still an entry: it joins a sleeping
     * player if there is one.
     */
    private void resume(Player player, DreamSession session) {
        activeSessions.put(player.getUniqueId(), session);
        if (session.getLastPointId() == null && session.getId() != null) {
            try {
                visits.recentVisits(session.getId(), 1).stream().findFirst()
                        .ifPresent(visit -> session.setLastPointId(visit.pointId()));
            } catch (SQLException e) {
                logger.warning("DreamTP could not read " + player.getName() + "'s last point: " + e.getMessage());
            }
        }
        schedule.reset(player, progressOf(session), () -> nextPointLogged(player, VisitReason.TIMER));
    }

    // Why a new dream's first teleport happens.
    private VisitReason entryReason(DreamSession session, VisitReason manualEntry) {
        if (manualEntry != null) {
            return manualEntry;
        }
        return session.getNewcomerWaveIndex() != null ? VisitReason.PLANNED_WAVE : VisitReason.JOIN_ELIGIBILITY;
    }

    private DreamSession startNew(Player player, boolean manual) throws SQLException {
        UUID playerId = player.getUniqueId();
        OriginalPosition origin = capture(player.getLocation());
        if (manual || !waves.isEnabled()) {
            return new DreamSession(playerId, origin);
        }
        Optional<NewcomerWave> due = waves.nextDue(playtimeTicks(player), completedWaves.completedBy(playerId));
        if (due.isEmpty()) {
            awaitNextWave(player);
            return null;
        }
        return new DreamSession(playerId, origin, due.get().index(), 0);
    }

    private boolean awaitNextWaveLogged(Player player) {
        try {
            return awaitNextWave(player);
        } catch (SQLException e) {
            logger.warning("DreamTP could not schedule " + player.getName() + "'s next wave: " + e.getMessage());
            return false;
        }
    }

    // Playing normally until the next wave is due; the countdown to it starts then. False if none is left.
    private boolean awaitNextWave(Player player) throws SQLException {
        Optional<NewcomerWave> next = waves.nextPending(completedWaves.completedBy(player.getUniqueId()));
        if (next.isEmpty()) {
            return false;
        }
        long ticksUntilDue = next.get().atPlaytimeTicks() - playtimeTicks(player);
        schedule.waitThenCountdown(
                player, ticksUntilDue, VisitProgress.of(0, next.get().visits()), () -> beginLogged(player, null));
        return true;
    }

    private long playtimeTicks(Player player) {
        return player.getStatistic(Statistic.PLAY_ONE_MINUTE);
    }

    /** Which visit of how many the player's dream is on; {@link VisitProgress#none()} if it has no known total. */
    public VisitProgress progress(Player player) {
        DreamSession session = activeSessions.get(player.getUniqueId());
        return session == null ? VisitProgress.none() : progressOf(session);
    }

    private VisitProgress progressOf(DreamSession session) {
        OptionalInt total = visitLimit.totalOf(session, this::registeredPoints);
        return total.isPresent() ? VisitProgress.of(session.getVisitsDone(), total.getAsInt()) : VisitProgress.none();
    }

    // Only asked for when the shown total is capped by the points; a failed lookup just leaves it uncapped.
    private int registeredPoints() {
        try {
            return points.findAll().size();
        } catch (SQLException e) {
            logger.warning("DreamTP could not count the showcase points: " + e.getMessage());
            return Integer.MAX_VALUE;
        }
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
        return isActive(player)
                && schedule.triggerNow(player, () -> nextPointLogged(player, VisitReason.INTERACTION));
    }

    private void nextPointLogged(Player player, VisitReason cause) {
        DreamSession session = activeSessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        try {
            nextPoint(player, session, cause);
        } catch (SQLException e) {
            logger.warning("DreamTP failed to move " + player.getName() + " on: " + e.getMessage());
        }
    }

    private void nextPoint(Player player, DreamSession session, VisitReason cause) throws SQLException {
        // A newer transition replaces any pending timer/countdown for this player.
        schedule.cancel(player);

        DreamContext context = new DreamContext(player, session);
        if (shouldEnd(context)) {
            endSession(player);
            return;
        }

        if (shared.getSettings().enabled() && sharedTransition(context, cause)) {
            return;
        }

        PointSelectionResult result = selection.select(selectionContext(session, visitedInThisDream(session)));
        if (result.isExhausted()) {
            if (!session.isCommitted()) {
                logger.warning("DreamTP did not start a dream for " + player.getName()
                        + ": there is no showcase point to send them to (none registered? see /dream add)");
            }
            endSession(player);
            return;
        }

        Optional<Destination> destination = destinationOf(result.point());
        if (destination.isEmpty()) {
            transitionFailed(player, session);
            return;
        }
        startTeleport(player, session, destination.get(), cause);
    }

    private PointSelectionContext selectionContext(DreamSession session, Set<Long> visited) throws SQLException {
        return new PointSelectionContext(points.findAll(), visited, recentPointIds(session));
    }

    // The latest visits of this dream, newest first, as many as the selection wants to look at.
    private List<Long> recentPointIds(DreamSession session) throws SQLException {
        int wanted = selection.recentPointsNeeded();
        List<Long> recent = new ArrayList<>();
        if (session.getId() != null && wanted > 0) {
            for (PointVisit visit : visits.recentVisits(session.getId(), wanted)) {
                recent.add(visit.pointId());
            }
        }
        return recent;
    }

    // The points this dream has arrived at so far (a dream with no arrival yet has no id and no visits).
    private Set<Long> visitedInThisDream(DreamSession session) throws SQLException {
        return session.getId() == null ? Set.of() : visits.visitedPointIds(session.getId());
    }

    private boolean shouldEnd(DreamContext context) {
        return endConditions.stream().anyMatch(condition -> condition.shouldEnd(context));
    }

    // The registered point itself; null world means it is in an unloaded/missing world, which skips it.
    private Optional<Destination> destinationOf(ShowcasePoint point) {
        World world = server.getWorld(point.getWorld());
        if (world == null) {
            logger.warning("DreamTP point \"" + point.getKey() + "\" is in unloaded/missing world "
                    + point.getWorld() + "; skipping it");
            return Optional.empty();
        }
        return Optional.of(new Destination(point, toLocation(point, world)));
    }

    private void startTeleport(Player player, DreamSession session, Destination destination, VisitReason reason) {
        // One sequence per player: a newer transition replaces an older pending one.
        session.cancelTeleport();
        TeleportSequence sequence = teleport.teleport(
                player, destination.location(),
                outcome -> onTeleportFinished(player, session, destination.point(), reason, outcome));
        if (sequence.isActive()) {
            session.setTeleport(sequence);
        }
    }

    /**
     * The shared part of a transition. True if it moved the player (or ended their dream); false means nobody
     * suitable was found and the caller does its ordinary point selection.
     */
    private boolean sharedTransition(DreamContext context, VisitReason cause) throws SQLException {
        if (context.session().isEntering()) {
            return joinSleeper(context, shared.joinTarget(context, sleepers()), VisitReason.SHARED_DREAM_JOIN);
        }
        SharedDreamsSettings settings = shared.getSettings();
        return switch (cause == VisitReason.INTERACTION ? settings.onTriggerTp() : settings.onTimerTp()) {
            case INDEPENDENT -> false;
            case ONE -> joinSleeper(context, shared.meetingTarget(context, sleepers()), VisitReason.SHARED_DREAM_MEET);
            case ALL -> moveEveryone(context, cause);
        };
    }

    // Sends only this player to the sleeper's point (their own spot or the registered point, per tp-mode).
    private boolean joinSleeper(DreamContext mover, Optional<DreamContext> target, VisitReason reason)
            throws SQLException {
        Optional<Destination> destination = target.isPresent() ? destinationAt(target.get()) : Optional.empty();
        if (destination.isEmpty()) {
            return false;
        }
        startTeleport(mover.player(), mover.session(), destination.get(), reason);
        return true;
    }

    // What a joiner takes over from a sleeper is always the sleeper's last point; tp-mode only decides where they land.
    private Optional<Destination> destinationAt(DreamContext sleeper) throws SQLException {
        long lastPointId = sleeper.session().getLastPointId();
        Optional<ShowcasePoint> point = points.findAll().stream().filter(p -> p.getId() == lastPointId).findFirst();
        if (point.isEmpty()) {
            return Optional.empty();    // removed since the sleeper arrived there
        }
        if (shared.getSettings().tpMode() == SharedDreamsSettings.TpMode.TO_PLAYER) {
            return Optional.of(new Destination(point.get(), sleeper.player().getLocation()));
        }
        return destinationOf(point.get());
    }

    /**
     * {@code all}: everyone who is asleep moves together - to one sleeper, or else to one freshly selected point.
     * A sleeper whose own dream is due to end ends first instead of being dragged along. When no point is left
     * for the triggerer, only their dream ends. With a fresh point the triggerer's visit is still their own
     * transition ({@code cause}, picked like a plain one - also when they are alone); only the others are moved by it.
     */
    private boolean moveEveryone(DreamContext triggerer, VisitReason cause) throws SQLException {
        List<DreamContext> sleepers = new ArrayList<>();
        for (DreamContext sleeper : sleepers()) {
            if (sleeper.session() != triggerer.session() && shouldEnd(sleeper)) {
                endSession(sleeper.player());
            } else {
                sleepers.add(sleeper);
            }
        }

        Optional<DreamContext> target = shared.gatherTarget(triggerer, sleepers);
        Optional<Destination> destination = target.isPresent() ? destinationAt(target.get()) : Optional.empty();
        List<DreamContext> movers = new ArrayList<>(sleepers);
        VisitReason othersReason = VisitReason.SHARED_DREAM_GATHER;
        VisitReason triggererReason = VisitReason.SHARED_DREAM_GATHER;
        if (destination.isPresent()) {
            movers.remove(target.get());
        } else {
            othersReason = VisitReason.SHARED_DREAM_ALL;
            triggererReason = cause;
            PointSelectionResult result = selection.select(
                    selectionContext(triggerer.session(), visitedBy(triggerer, sleepers)));
            if (result.isExhausted()) {
                endSession(triggerer.player());
                return true;
            }
            destination = destinationOf(result.point());
            if (destination.isEmpty()) {
                transitionFailed(triggerer.player(), triggerer.session());
                return true;
            }
        }

        for (DreamContext mover : movers) {
            schedule.cancel(mover.player());
            VisitReason reason = mover.session() == triggerer.session() ? triggererReason : othersReason;
            startTeleport(mover.player(), mover.session(), new Destination(
                    destination.get().point(), destination.get().location().clone()), reason);
        }
        return true;
    }

    // Whose history decides the fresh point of an `all` transition: the triggerer's, or everyone's together.
    private Set<Long> visitedBy(DreamContext triggerer, List<DreamContext> sleepers) throws SQLException {
        if (shared.getSettings().allPointSelection() == SharedDreamsSettings.AllPointSelection.TRIGGERER) {
            return visitedInThisDream(triggerer.session());
        }
        Set<Long> visited = new HashSet<>();
        for (DreamContext sleeper : sleepers) {
            visited.addAll(visitedInThisDream(sleeper.session()));
        }
        return visited;
    }

    // Online players with a live dream: the pool shared behaviour works on. There is no membership beyond this.
    private List<DreamContext> sleepers() {
        List<DreamContext> sleepers = new ArrayList<>();
        for (DreamSession session : activeSessions.values()) {
            Player online = server.getPlayer(session.getPlayerId());
            if (online != null && online.isOnline()) {
                sleepers.add(new DreamContext(online, session));
            }
        }
        return sleepers;
    }

    // Progress (the durable dream, the visit, the last point) is committed only once the player
    // actually reached the point; a failure leaves the previous stable state untouched.
    private void onTeleportFinished(
            Player player, DreamSession session, ShowcasePoint point, VisitReason reason, TeleportOutcome outcome) {
        if (activeSessions.get(session.getPlayerId()) != session) {
            return;     // the dream ended or the player left while this was in flight
        }
        if (outcome != TeleportOutcome.ARRIVED) {
            transitionFailed(player, session);
            return;
        }

        try {
            if (!session.isCommitted()) {
                session.setId(sessions.start(session));
                session.markCommitted();
            }
            visits.recordVisit(session.getPlayerId(), point.getId(), reason, session.getId());
            sessions.recordArrival(session.getPlayerId());
            session.recordArrival();
            session.setLastPointId(point.getId());
            session.setLastArrivalMillis(System.currentTimeMillis());
            session.finishEntering();
        } catch (SQLException e) {
            logger.warning("DreamTP failed to save progress for " + player.getName() + ": " + e.getMessage());
        }
        if (player.isOnline()) {
            schedule.reset(player, progressOf(session), () -> nextPointLogged(player, VisitReason.TIMER));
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
            schedule.reset(player, progressOf(session), () -> nextPointLogged(player, VisitReason.TIMER));
        }
    }

    /**
     * Ends the dream: cancels any pending teleport, and (if the player ever arrived anywhere) runs the
     * exit action and persists the end - a newcomer wave also as completed, after which the player waits
     * for the next one. A dream that never arrived has nothing to exit from or persist (and no wave to wait for).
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
            if (session.getNewcomerWaveIndex() != null) {
                completedWaves.markCompleted(playerId, session.getNewcomerWaveIndex());
            }
            sessions.end(playerId);
            if (waves.isEnabled() && player.isOnline()) {
                awaitNextWave(player);
            }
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
