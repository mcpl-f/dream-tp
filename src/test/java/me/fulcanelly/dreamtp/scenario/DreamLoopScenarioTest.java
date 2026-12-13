package me.fulcanelly.dreamtp.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.SharedDreams;
import me.fulcanelly.dreamtp.dream.finish.action.DreamExitAction;
import me.fulcanelly.dreamtp.dream.finish.condition.VisitLimitEndCondition;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.PointVisit;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;
import me.fulcanelly.dreamtp.dream.model.VisitReason;
import me.fulcanelly.dreamtp.dream.presentation.CountdownPresenter;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.NewcomerWaveRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.dream.selection.CyclicPointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.selection.FinitePointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.support.FakeScheduler;
import me.fulcanelly.dreamtp.support.VisitLog;
import me.fulcanelly.dreamtp.teleport.DirectTeleportStrategy;
import me.fulcanelly.dreamtp.teleport.HopTeleportStrategy;
import me.fulcanelly.dreamtp.teleport.SafeLocationFinder;
import me.fulcanelly.dreamtp.teleport.TeleportEffects;
import me.fulcanelly.dreamtp.teleport.TeleportStrategy;

/**
 * The gameplay loop end to end: real coordinator, schedule, selection, strategies and repositories
 * (in-memory SQLite) on a virtual clock. Only Bukkit itself is mocked.
 *
 * Timeline with interval 30s + countdown 3s: a dream teleports 660 ticks after each arrival.
 */
class DreamLoopScenarioTest {

    private static final long INTERVAL_TICKS = 30 * 20;
    private static final long DUE_TICKS = INTERVAL_TICKS + 3 * 20;

    private final FakeScheduler clock = new FakeScheduler();
    private final Player player = mock(Player.class);
    private final World world = mock(World.class);
    private final Server server = mock(Server.class);
    private final CountdownPresenter presenter = mock(CountdownPresenter.class);
    private final DreamExitAction exit = mock(DreamExitAction.class);
    private final List<Location> teleports = new ArrayList<>();
    /** Visit counts as seen at the moment of each teleport call (to prove nothing is committed early). */
    private final List<Map<Long, Integer>> visitsAtTeleport = new ArrayList<>();
    private boolean teleportSucceeds = true;
    private boolean failOnlyTheExactPoint;

    private Connection connection;
    private ShowcasePointRepository points;
    private PointVisitRepository visits;
    private DreamSessionRepository sessions;
    private UUID playerId;
    private DreamSchedule lastSchedule;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        points = new ShowcasePointRepository(connection);
        visits = new PointVisitRepository(connection);
        sessions = new DreamSessionRepository(connection);

        playerId = UUID.randomUUID();
        when(world.getName()).thenReturn("world");
        when(server.getWorld("world")).thenReturn(world);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getName()).thenReturn("newbie");
        when(player.isOnline()).thenReturn(true);
        when(player.getLocation()).thenReturn(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        when(player.teleport(any(Location.class))).thenAnswer(invocation -> {
            Location destination = invocation.getArgument(0);
            teleports.add(destination);
            visitsAtTeleport.add(visitCounts());
            boolean isExactPoint = destination.getX() % 100 == 0;
            return teleportSucceeds && !(failOnlyTheExactPoint && isExactPoint);
        });

        // Three points at x = 100 / 200 / 300 (exact-point coordinates are multiples of 100).
        points.insert("point/a", null, "admin", "world", 100, 64, 0, 10f, 5f);
        points.insert("point/b", null, "admin", "world", 200, 64, 0, 20f, 5f);
        points.insert("point/c", null, "admin", "world", 300, 64, 0, 30f, 5f);
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    private Map<Long, Integer> visitCounts() {
        try {
            return new HashMap<>(visits.visitCountsFor(playerId));
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private DreamCoordinator coordinator(TeleportStrategy teleport) {
        return coordinator(teleport, 0);
    }

    /** {@code maxVisits}: the global visit limit of {@code finish.mode} (0 = none); selection is finite, random. */
    private DreamCoordinator coordinator(TeleportStrategy teleport, int maxVisits) {
        return coordinator(teleport, maxVisits, new FinitePointSelectionStrategy(true, new Random(11)));
    }

    private DreamCoordinator coordinator(TeleportStrategy teleport, int maxVisits, PointSelectionStrategy selection) {
        ScheduleSettings settings = new ScheduleSettings(0, 30, 3, ScheduleSettings.CountdownDisplay.CHAT);
        NewcomerWaves noWaves = new NewcomerWaves(new NewcomerSettings(List.of()));
        VisitLimitEndCondition visitLimit = new VisitLimitEndCondition(noWaves, maxVisits, true);
        return new DreamCoordinator(
                sessions, points, visits,
                new NewcomerWaveRepository(connection),
                noWaves,
                List.of(),
                selection,
                new SharedDreams(SharedDreamsSettings.disabled(), visits, new Random()),
                List.of(visitLimit), visitLimit, exit, teleport,
                lastSchedule = new DreamSchedule(clock.plugin(), settings, presenter),
                server, Logger.getLogger("scenario"));
    }

    /** Two intermediate hops at a fixed spot near each target, then the exact point. */
    private TeleportStrategy twoHopStrategy() {
        SafeLocationFinder finder = mock(SafeLocationFinder.class);
        when(finder.findNear(any(Location.class), anyDouble())).thenAnswer(invocation -> {
            Location target = invocation.getArgument(0);
            return Optional.of(new Location(world, target.getX() + 1.5, 64, 1.5));
        });
        return new HopTeleportStrategy(
                clock.plugin(), new HopSettings(2, 14, 350), mock(TeleportEffects.class), finder);
    }

    private DreamCoordinator directCoordinator() {
        return coordinator(new DirectTeleportStrategy(mock(TeleportEffects.class)));
    }

    // ---- 3. timer preemption ----

    @Test
    void interactionPreemptsTheOldTimerAndArrivalStartsAFreshOne() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);                  // arrive A at t=0 -> timer A due at t=660
        assertEquals(1, teleports.size());

        clock.advance(400);
        assertTrue(dream.interrupt(player));            // interaction at t=400 -> immediate B
        clock.advance(1);
        assertEquals(2, teleports.size());              // arrived B at t=401

        clock.advance(1060 - 401);                      // past A's old deadline (660), before B's fresh one (1061)
        assertEquals(2, teleports.size(), "the old A timer must never fire");

        clock.advance(1);                               // t=1061: B's fresh timer is due
        assertEquals(3, teleports.size());
    }

    @Test
    void interactionDuringCountdownPreemptsIt() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);

        clock.advance(INTERVAL_TICKS + 20);             // countdown running: showed 3, then 2
        verify(presenter).show(player, 3, VisitProgress.none());
        verify(presenter).show(player, 2, VisitProgress.none());

        assertTrue(dream.interrupt(player));
        clock.advance(1);
        assertEquals(2, teleports.size());
        clock.advance(100);                             // the old countdown would have shown 1 and fired by now

        verify(presenter, never()).show(player, 1, VisitProgress.none());     // the old countdown never reached 1
        assertEquals(2, teleports.size());
    }

    @Test
    void severalInteractionEventsOfOneActionMoveThePlayerOnlyOnce() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);

        assertTrue(dream.interrupt(player));
        assertFalse(dream.interrupt(player));
        assertFalse(dream.interrupt(player));
        clock.advance(1);

        assertEquals(2, teleports.size());
    }

    // ---- 4. finite selection ----

    @Test
    void finiteDreamVisitsEachPointOnceThenEndsCleanly() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);                  // first arrival
        for (int i = 0; i < 2; i++) {
            clock.advance(DUE_TICKS);
        }
        assertEquals(3, teleports.size());
        assertTrue(dream.isActive(player));

        clock.advance(DUE_TICKS);                       // nothing unseen is left

        assertEquals(3, teleports.size());
        assertEquals(List.of(100.0, 200.0, 300.0), teleports.stream().map(Location::getX).sorted().toList());
        assertEquals(Map.of(1L, 1, 2L, 1, 3L, 1), visitCounts());
        verify(exit, times(1)).finish(any(DreamContext.class));
        assertFalse(dream.isActive(player));
        assertTrue(sessions.findActive(playerId).isEmpty());
        assertEquals(0, clock.pending(), "no orphan timers once the dream is over");
    }

    /*
     * arrive at X -> visit logged
     *   30s later arrive at Y -> visit logged
     *   30s later arrive at Z -> visit logged
     *     -> recent visits, newest first: Z, Y, X
     */
    @Test
    void everyFinalArrivalIsLoggedInArrivalOrder() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);
        clock.advance(DUE_TICKS);
        clock.advance(DUE_TICKS);

        // Points sit at x = 100 / 200 / 300 and have ids 1 / 2 / 3.
        List<Long> arrivals = teleports.stream().map(destination -> (long) destination.getX() / 100).toList();
        long dreamId = sessions.findActive(playerId).orElseThrow().getId();
        List<Long> newestFirst = visits.recentVisits(dreamId, 10).stream().map(PointVisit::pointId).toList();

        assertEquals(3, arrivals.size());
        assertEquals(List.of(arrivals.get(2), arrivals.get(1), arrivals.get(0)), newestFirst);
    }

    /*
     * dream 1 visits point a, b, c (finite: each once) -> nothing unseen is left -> it ends
     * dream 2 starts later                             -> all three points are available to it again
     */

    @Test
    void aNewDreamCanVisitEveryPointAgainAfterAnEarlierDreamVisitedThemAll() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);
        clock.advance(DUE_TICKS);
        clock.advance(DUE_TICKS);
        clock.advance(DUE_TICKS);
        assertFalse(dream.isActive(player), "the first dream visited everything and ended");
        assertEquals(3, teleports.size());

        dream.beginOrContinue(player);

        assertEquals(4, teleports.size(), "the second dream was not stopped by the first one's history");
        assertTrue(dream.isActive(player));
        assertEquals(4, visitCounts().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void zeroRegisteredPointsEndsTheNewDreamCleanlyWithoutAnythingStuckActive() throws SQLException {
        points.removeByKey("point/a");
        points.removeByKey("point/b");
        points.removeByKey("point/c");
        DreamCoordinator dream = directCoordinator();
        List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger.getLogger("scenario").addHandler(handler);

        try {
            dream.beginOrContinue(player);
        } finally {
            Logger.getLogger("scenario").removeHandler(handler);
        }

        assertEquals(1, warnings.size(), "the admin is told in the console why nothing happened");
        assertTrue(warnings.get(0).contains("did not start a dream for") && warnings.get(0).contains("no showcase point"));
        assertTrue(teleports.isEmpty());
        assertFalse(dream.isActive(player));
        assertTrue(sessions.findActive(playerId).isEmpty());
        assertEquals(0, clock.pending());
        verify(exit, never()).finish(any(DreamContext.class));
    }

    // ---- 5. state commit ordering ----

    @Test
    void failedFirstTeleportLeavesNoActiveDreamBehind() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        teleportSucceeds = false;

        dream.beginOrContinue(player);

        assertEquals(1, teleports.size());
        assertTrue(visitCounts().isEmpty(), "failed arrival must not count as a visit");
        assertFalse(dream.isActive(player));
        assertTrue(sessions.findActive(playerId).isEmpty(), "nothing durable may be left active");
        assertEquals(0, clock.pending());
        verify(exit, never()).finish(any(DreamContext.class));
    }

    @Test
    void firstSuccessfulArrivalMakesTheDreamDurable() throws SQLException {
        DreamCoordinator dream = directCoordinator();

        dream.beginOrContinue(player);

        assertTrue(dream.isActive(player));
        assertTrue(sessions.findActive(playerId).isPresent());
        assertEquals(1, visitCounts().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void failedLaterTeleportKeepsPreviousProgressAndRetriesAfterAFreshInterval() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);                  // arrived at the first point
        Map<Long, Integer> afterFirst = visitCounts();

        teleportSucceeds = false;
        clock.advance(DUE_TICKS);                       // second teleport is refused
        assertEquals(2, teleports.size());
        assertEquals(afterFirst, visitCounts(), "a refused teleport must not add a visit");
        assertTrue(dream.isActive(player));
        assertTrue(sessions.findActive(playerId).isPresent());

        teleportSucceeds = true;
        clock.advance(DUE_TICKS);                       // retry after a fresh interval

        assertEquals(3, teleports.size());
        assertEquals(2, visitCounts().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void visitIsCommittedOnlyAfterTheExactPointIsReachedNotDuringHops() throws SQLException {
        DreamCoordinator dream = coordinator(twoHopStrategy());

        dream.beginOrContinue(player);
        clock.advance(100);

        assertEquals(3, teleports.size());              // 2 hops + exact point
        assertTrue(visitsAtTeleport.get(0).isEmpty());
        assertTrue(visitsAtTeleport.get(1).isEmpty());
        assertTrue(visitsAtTeleport.get(2).isEmpty(), "committed after the final teleport returned, not during it");
        assertEquals(1, visitCounts().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void refusedFinalHopRecordsNoVisit() throws SQLException {
        failOnlyTheExactPoint = true;
        DreamCoordinator dream = coordinator(twoHopStrategy());

        dream.beginOrContinue(player);
        clock.advance(100);

        assertEquals(3, teleports.size());
        assertTrue(visitCounts().isEmpty());
    }

    // ---- visit reasons (debug column) ----

    /*
     * dream starts on join eligibility -> visit: join_eligibility
     *   its timer runs out             -> visit: timer
     *   a protected interaction        -> visit: interaction
     * player starts it by a bed bounce -> visit: manual_entry_bed
     * an admin starts it for them      -> visit: manual_entry_admin
     * player rejoins a saved dream     -> nothing at once; the next visit says what triggered it (timer here)
     */

    @Test
    void everyVisitRemembersWhatTriggeredIt() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);
        clock.advance(DUE_TICKS);
        assertTrue(dream.interrupt(player));
        clock.advance(1);

        assertEquals(List.of("join_eligibility", "timer", "interaction"), VisitLog.reasons(connection, playerId));
    }

    @Test
    void aDreamStartedByABedBounceIsLabelledManual() throws SQLException {
        DreamCoordinator dream = directCoordinator();

        dream.beginManual(player);
        clock.advance(1);

        assertEquals(List.of("manual_entry_bed"), VisitLog.reasons(connection, playerId));
    }

    @Test
    void aDreamStartedByAnAdminIsLabelledAsTheirs() throws SQLException {
        DreamCoordinator dream = directCoordinator();

        dream.beginManual(player, VisitReason.MANUAL_ENTRY_ADMIN);
        clock.advance(1);

        assertEquals(List.of("manual_entry_admin"), VisitLog.reasons(connection, playerId));
    }

    @Test
    void theFirstVisitAfterRejoiningIsLabelledByWhatTriggeredIt() throws SQLException {
        DreamCoordinator beforeRestart = directCoordinator();
        DreamSchedule oldSchedule = lastSchedule;
        beforeRestart.beginOrContinue(player);
        oldSchedule.cancelAll();
        beforeRestart.shutdown();
        DreamCoordinator afterRestart = directCoordinator();

        afterRestart.beginOrContinue(player);
        clock.advance(DUE_TICKS);

        assertEquals(List.of("join_eligibility", "timer"), VisitLog.reasons(connection, playerId));
    }

    // ---- point-selection: random-order and ensure-last-points-uniq ----

    /*
     * finite, random-order: false         -> the points come in registration order: 1, 2, 3 (then the dream ends)
     * cyclic, ensure-last-points-uniq: 2  -> every point differs from the two before it (3 points: a strict round)
     *                                        - the last visits are read from this dream's events, not kept in memory
     */

    @Test
    void finiteInOrderVisitsThePointsInRegistrationOrder() throws SQLException {
        DreamCoordinator dream = coordinator(
                new DirectTeleportStrategy(mock(TeleportEffects.class)), 0, new FinitePointSelectionStrategy(false));

        dream.beginOrContinue(player);
        clock.advance(DUE_TICKS);
        clock.advance(DUE_TICKS);

        assertEquals(List.of(100.0, 200.0, 300.0), teleports.stream().map(Location::getX).toList());
    }

    @Test
    void cyclicAvoidsTheDreamsLastTwoVisitsReadFromItsEvents() throws SQLException {
        DreamCoordinator dream = coordinator(
                new DirectTeleportStrategy(mock(TeleportEffects.class)), 0,
                new CyclicPointSelectionStrategy(true, 2, new Random(5)));

        dream.beginOrContinue(player);
        for (int i = 0; i < 12; i++) {
            clock.advance(DUE_TICKS);
        }

        List<Double> x = teleports.stream().map(Location::getX).toList();
        assertEquals(13, x.size());
        for (int i = 2; i < x.size(); i++) {
            assertTrue(!x.get(i).equals(x.get(i - 1)) && !x.get(i).equals(x.get(i - 2)),
                    "visit " + i + " repeated one of the last two: " + x);
        }
    }

    // ---- global visit limit (finish.mode: max-visits) ----

    /*
     * third bounce on the bed -> the next tick: first teleport, no countdown       (3 points, finite, max-visits 2)
     *   at the first point    -> chat lines say "(1/2)"
     *   second teleport       -> chat lines say "(2/2)"
     *   usual interval + countdown, then the dream ends (not stopped by the points: only 2 of 3 were visited)
     *
     * max-visits 5 with 3 points (finite) -> the shown total is "(1/3)", never more than the points
     * a dream started by join eligibility gets the same limit
     */

    @Test
    void aBedBounceDreamStartsAtOnceCountsItsVisitsAndEndsAtTheLimit() throws SQLException {
        DreamCoordinator dream = coordinator(new DirectTeleportStrategy(mock(TeleportEffects.class)), 2);

        dream.beginManual(player);
        assertEquals(0, teleports.size(), "not inside the event that started it, but on the next tick");
        clock.advance(1);

        assertEquals(1, teleports.size());
        verify(presenter, never()).show(any(Player.class), anyLong(), any(VisitProgress.class));
        clock.advance(INTERVAL_TICKS + 20);
        verify(presenter).show(player, 3, new VisitProgress(1, 2));
        clock.advance(DUE_TICKS - INTERVAL_TICKS - 20);
        assertEquals(2, teleports.size());
        clock.advance(INTERVAL_TICKS + 20);
        verify(presenter).show(player, 3, new VisitProgress(2, 2));
        assertTrue(dream.isActive(player), "the player stays at the last point through the usual interval");

        clock.advance(DUE_TICKS - INTERVAL_TICKS - 20);

        assertEquals(2, teleports.size());
        verify(exit, times(1)).finish(any(DreamContext.class));
        assertFalse(dream.isActive(player));
    }

    @Test
    void theShownTotalIsNeverMoreThanTheRegisteredPointsWithFiniteSelection() throws SQLException {
        DreamCoordinator dream = coordinator(new DirectTeleportStrategy(mock(TeleportEffects.class)), 5);

        dream.beginManual(player);
        clock.advance(1);
        clock.advance(INTERVAL_TICKS + 20);

        verify(presenter).show(player, 3, new VisitProgress(1, 3));
    }

    @Test
    void aDreamStartedByJoinEligibilityGetsTheGlobalLimitToo() throws SQLException {
        DreamCoordinator dream = coordinator(new DirectTeleportStrategy(mock(TeleportEffects.class)), 2);

        dream.beginOrContinue(player);
        clock.advance(DUE_TICKS);
        clock.advance(DUE_TICKS);

        assertEquals(2, teleports.size());
        assertFalse(dream.isActive(player));
    }

    // ---- leaving by bed ----

    /*
     * dream running (arrived at a point, timer counting)
     *   the player leaves (bed bounces) -> next tick: exit action, dream ended for good, nothing left scheduled
     * hops still on their way
     *   the player leaves               -> the rest of the hops never happen; nothing was reached, nothing stored
     */

    @Test
    void leavingEndsTheDreamOnTheNextTickAndStopsEverythingPending() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);                  // arrived at the first point; timer running

        dream.leave(player);
        assertTrue(dream.isActive(player), "not inside the event that asked for it, but on the next tick");
        clock.advance(1);

        verify(exit, times(1)).finish(any(DreamContext.class));
        assertFalse(dream.isActive(player));
        assertTrue(sessions.findActive(playerId).isEmpty());
        assertEquals(0, clock.pending());
        clock.advance(3 * DUE_TICKS);
        assertEquals(1, teleports.size(), "the old timer must not move a player who left");
    }

    @Test
    void leavingBetweenHopsDropsTheRestOfTheSequence() throws SQLException {
        DreamCoordinator dream = coordinator(twoHopStrategy());
        dream.beginOrContinue(player);                  // first hop done, two more pending

        dream.leave(player);
        clock.advance(200);

        assertEquals(1, teleports.size());
        assertFalse(dream.isActive(player));
        assertTrue(visitCounts().isEmpty());
        assertEquals(0, clock.pending());
    }

    // ---- quit / rejoin ----

    @Test
    void quitCancelsAllLiveWorkButKeepsTheDurableDreamAndVisits() throws SQLException {
        DreamCoordinator dream = directCoordinator();
        dream.beginOrContinue(player);                  // arrived at the first point; timer running
        Map<Long, Integer> visitsBeforeQuit = visitCounts();

        dream.onQuit(player);
        clock.advance(3 * DUE_TICKS);

        assertEquals(1, teleports.size(), "a player who left must not be teleported");
        assertEquals(0, clock.pending());
        assertFalse(dream.isActive(player));
        assertTrue(sessions.findActive(playerId).isPresent(), "the durable dream must survive the quit");
        assertEquals(visitsBeforeQuit, visitCounts());
    }

    @Test
    void rejoinResumesTheSavedDreamWithoutTeleportingAndKeepsGoingOnAFreshTimer() throws SQLException {
        DreamCoordinator beforeRestart = directCoordinator();
        DreamSchedule oldSchedule = lastSchedule;
        beforeRestart.beginOrContinue(player);
        oldSchedule.cancelAll();                        // a restart kills all live timers
        beforeRestart.shutdown();
        var firstOrigin = sessions.findActive(playerId).orElseThrow().getOriginal();
        // Server restart: a brand-new coordinator knows nothing live, only the database.
        DreamCoordinator afterRestart = directCoordinator();
        assertTrue(sessions.findActive(playerId).isPresent());
        when(player.getLocation()).thenReturn(new Location(world, 999.5, 70, 999.5));   // where they rejoin

        afterRestart.beginOrContinue(player);

        assertEquals(1, teleports.size(), "resuming teleports nobody: the player is where they were");
        assertTrue(afterRestart.isActive(player));
        assertEquals(1, clock.pending(), "only the regular timer is running");
        clock.advance(DUE_TICKS - 1);
        assertEquals(1, teleports.size(), "the next teleport waits for the whole interval and countdown");

        clock.advance(1);

        assertEquals(2, teleports.size());
        assertEquals(2, visitCounts().values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(2, visitCounts().size(), "finite selection must not repeat the already visited point");
        assertEquals(firstOrigin, sessions.findActive(playerId).orElseThrow().getOriginal());
        clock.advance(DUE_TICKS);                       // and it keeps going on the regular schedule
        assertEquals(3, teleports.size());
    }

    @Test
    void rejoinNeverResumesAnOldPartialHopSequence() throws SQLException {
        DreamCoordinator dream = coordinator(twoHopStrategy());
        dream.beginOrContinue(player);                  // first hop done, two more pending
        assertEquals(1, teleports.size());

        dream.onQuit(player);
        clock.advance(200);

        assertEquals(1, teleports.size(), "the old hop sequence must not continue after the quit");
        assertTrue(sessions.findActive(playerId).isEmpty(), "the first point was never reached: nothing durable");

        dream.beginOrContinue(player);                  // rejoin: a whole new sequence
        clock.advance(200);

        assertEquals(1 + 3, teleports.size());
    }

    @Test
    void quittingMidHopOfALaterTransitionLeavesProgressAsItWas() throws SQLException {
        DreamCoordinator dream = coordinator(twoHopStrategy());
        dream.beginOrContinue(player);
        clock.advance(100);                             // first point reached (2 hops + exact)
        Map<Long, Integer> stable = visitCounts();
        assertEquals(3, teleports.size());

        assertTrue(dream.interrupt(player));
        clock.advance(1);                               // second transition: first hop happens
        assertEquals(4, teleports.size());
        dream.onQuit(player);
        clock.advance(300);

        assertEquals(4, teleports.size());
        assertEquals(stable, visitCounts());
        assertTrue(sessions.findActive(playerId).isPresent());
        assertEquals(0, clock.pending());
    }

    @Test
    void shutdownLeavesNoPendingWorkAndKeepsTheDurableDream() throws SQLException {
        DreamCoordinator dream = coordinator(twoHopStrategy());
        dream.beginOrContinue(player);
        clock.advance(100);
        dream.interrupt(player);
        clock.advance(1);                               // mid-hop of the second transition

        dream.shutdown();                               // what DreamTpRuntime.stop() does, together with:
        lastSchedule.cancelAll();
        clock.advance(300);

        assertEquals(4, teleports.size());
        assertTrue(sessions.findActive(playerId).isPresent());
    }
}
