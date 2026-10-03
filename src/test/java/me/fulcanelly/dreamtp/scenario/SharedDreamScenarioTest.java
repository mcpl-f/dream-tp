package me.fulcanelly.dreamtp.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.AllPointSelection;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.JoinTarget;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.TpMode;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.TransitionShare;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.SharedDreams;
import me.fulcanelly.dreamtp.dream.finish.action.DreamExitAction;
import me.fulcanelly.dreamtp.dream.finish.condition.VisitLimitEndCondition;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.model.VisitReason;
import me.fulcanelly.dreamtp.dream.presentation.CountdownPresenter;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.NewcomerWaveRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionContext;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionResult;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.support.FakeScheduler;
import me.fulcanelly.dreamtp.support.VisitLog;
import me.fulcanelly.dreamtp.teleport.DirectTeleportStrategy;
import me.fulcanelly.dreamtp.teleport.TeleportEffects;

/**
 * Players who are asleep at the same time, end to end: the real coordinator, schedule, shared-dream logic and
 * repositories (in-memory SQLite) on a virtual clock; only Bukkit is mocked. Points are castle / church / bridge / tower
 * at x = 100 / 200 / 300 / 400, and the point chosen by plain selection is scripted with {@link #script}.
 *
 * A dream teleports on its own 660 ticks after each arrival; an interaction (trigger) teleports the next tick.
 */
class SharedDreamScenarioTest {

    private static final long DUE_TICKS = 30 * 20 + 3 * 20;

    private final FakeScheduler clock = new FakeScheduler();
    private final World world = mock(World.class);
    private final Server server = mock(Server.class);
    private final CountdownPresenter presenter = mock(CountdownPresenter.class);
    private final DreamExitAction exit = mock(DreamExitAction.class);

    /** Where each player stands, and every location they were teleported to. */
    private final Map<Player, Location> standing = new HashMap<>();
    private final Map<Player, List<Location>> teleports = new HashMap<>();
    private final Deque<String> scriptedPoints = new ArrayDeque<>();
    private final List<PointSelectionContext> selections = new ArrayList<>();
    private final Set<Player> dueToEnd = new HashSet<>();

    /** The global visit limit (finish.mode: max-visits); 0 = none. */
    private int maxVisits;

    private Connection connection;
    private ShowcasePointRepository points;
    private PointVisitRepository visits;
    private DreamSessionRepository sessions;
    private DreamCoordinator dream;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        points = new ShowcasePointRepository(connection);
        visits = new PointVisitRepository(connection);
        sessions = new DreamSessionRepository(connection);

        when(world.getName()).thenReturn("world");
        when(server.getWorld("world")).thenReturn(world);
        points.insert("castle", null, "admin", "world", 100, 64, 0, 0f, 0f);
        points.insert("church", null, "admin", "world", 200, 64, 0, 0f, 0f);
        points.insert("bridge", null, "admin", "world", 300, 64, 0, 0f, 0f);
        points.insert("tower", null, "admin", "world", 400, 64, 0, 0f, 0f);
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    /** A window of one point, timers independent: the other knobs each test turns itself. */
    private void sharedDreams(TpMode tpMode, TransitionShare onTrigger, TransitionShare onTimer) {
        sharedDreams(true, tpMode, onTrigger, onTimer, AllPointSelection.TRIGGERER, 1);
    }

    private void sharedDreams(boolean enabled, TpMode tpMode, TransitionShare onTrigger, TransitionShare onTimer,
            AllPointSelection allPointSelection, int window) {
        SharedDreamsSettings settings = new SharedDreamsSettings(
                enabled, tpMode, JoinTarget.RANDOM, onTrigger, onTimer, allPointSelection, window);
        NewcomerWaves noWaves = new NewcomerWaves(new NewcomerSettings(List.of()));
        VisitLimitEndCondition visitLimit = new VisitLimitEndCondition(noWaves, maxVisits, true);
        dream = new DreamCoordinator(
                sessions, points, visits,
                new NewcomerWaveRepository(connection),
                noWaves,
                List.of(),
                context -> {
                    selections.add(context);
                    if (scriptedPoints.isEmpty()) {
                        return PointSelectionResult.exhausted();
                    }
                    return PointSelectionResult.point(point(scriptedPoints.poll()));
                },
                new SharedDreams(settings, visits, new Random(3)),
                List.of(context -> dueToEnd.contains(context.player()), visitLimit),
                visitLimit, exit,
                new DirectTeleportStrategy(mock(TeleportEffects.class)),
                new DreamSchedule(
                        clock.plugin(), new ScheduleSettings(0, 30, 3, ScheduleSettings.CountdownDisplay.CHAT),
                        presenter),
                server, Logger.getLogger("shared-scenario"));
    }

    /** The points the plain selection hands out next, in order; once they run out the player's dream is exhausted. */
    private void script(String... pointKeys) {
        scriptedPoints.addAll(List.of(pointKeys));
    }

    private ShowcasePoint point(String key) {
        try {
            return points.findByKey(key).orElseThrow();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private Location spotOf(String pointKey) {
        ShowcasePoint point = point(pointKey);
        return new Location(world, point.getX(), point.getY(), point.getZ(), point.getYaw(), point.getPitch());
    }

    private Player player(String name) {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        standing.put(player, new Location(world, 0.5, 64, 0.5));
        teleports.put(player, new ArrayList<>());
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn(name);
        when(player.isOnline()).thenReturn(true);
        when(player.getLocation()).thenAnswer(invocation -> standing.get(player).clone());
        when(player.teleport(any(Location.class))).thenAnswer(invocation -> {
            Location destination = invocation.getArgument(0);
            teleports.get(player).add(destination);
            standing.put(player, destination);
            return true;
        });
        when(server.getPlayer(id)).thenReturn(player);
        return player;
    }

    private Map<Long, Integer> visitsOf(Player player) throws SQLException {
        return visits.visitCountsFor(player.getUniqueId());
    }

    private long idOf(String pointKey) {
        return point(pointKey).getId();
    }

    private Location lastTeleportOf(Player player) {
        List<Location> all = teleports.get(player);
        return all.get(all.size() - 1);
    }

    // What triggered each of the player's visits, oldest first (the debug column of the event log).
    private List<String> reasonsOf(Player player) throws SQLException {
        return VisitLog.reasons(connection, player.getUniqueId());
    }

    private int teleportsOf(Player player) {
        return teleports.get(player).size();
    }

    private void trigger(Player player) {
        assertTrue(dream.interrupt(player));
    }

    /*
     * A asleep @ castle (walked a few blocks away)         B starts a dream
     *    to-player:  B lands on A's exact spot             to-point:  B lands on the castle point itself
     *    either way: B's last point is castle and castle is a visit of B's; A does not move, A gets no new visit
     *
     * the same joining happens when B resumes a saved dream, and never when sharing is off
     */

    @Test
    void entrantLandsOnTheSleepersExactSpotAndTakesOverTheirLastPoint() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ONE, TransitionShare.INDEPENDENT);
        Player a = player("A");
        Player b = player("B");
        script("castle");
        dream.beginOrContinue(a);
        standing.put(a, new Location(world, 105.5, 64, 7.5));

        dream.beginOrContinue(b);

        assertEquals(List.of(new Location(world, 105.5, 64, 7.5)), teleports.get(b));
        assertEquals(1, teleportsOf(a), "the sleeper must not move");
        assertEquals(Map.of(idOf("castle"), 1), visitsOf(b));
        assertEquals(Map.of(idOf("castle"), 1), visitsOf(a), "the sleeper gets no new visit");
        assertEquals(1, selections.size(), "the entrant was not sent through point selection");
        assertEquals(List.of("shared_dream_join"), reasonsOf(b));
        assertEquals(List.of("join_eligibility"), reasonsOf(a));
    }

    @Test
    void entrantCanBeSentToTheSleepersRegisteredPointInstead() throws SQLException {
        sharedDreams(TpMode.TO_POINT, TransitionShare.ONE, TransitionShare.INDEPENDENT);
        Player a = player("A");
        Player b = player("B");
        script("castle");
        dream.beginOrContinue(a);
        standing.put(a, new Location(world, 105.5, 64, 7.5));

        dream.beginOrContinue(b);

        assertEquals(List.of(spotOf("castle")), teleports.get(b));
        assertEquals(Map.of(idOf("castle"), 1), visitsOf(b));
    }

    @Test
    void enteringIsNotATriggerSoNobodyElseIsMovedEvenWithAllOnTrigger() throws SQLException {
        sharedDreams(TpMode.TO_POINT, TransitionShare.ALL, TransitionShare.ALL);
        Player a = player("A");
        Player b = player("B");
        Player c = player("C");
        script("castle");
        dream.beginOrContinue(a);
        dream.beginOrContinue(b);

        dream.beginOrContinue(c);

        assertEquals(1, teleportsOf(a));
        assertEquals(1, teleportsOf(b));
        assertEquals(1, teleportsOf(c));
    }

    @Test
    void aResumedDreamJoinsASleeperOnItsFirstTransitionNotOnResume() throws SQLException {
        sharedDreams(TpMode.TO_POINT, TransitionShare.ONE, TransitionShare.INDEPENDENT);
        Player a = player("A");
        Player b = player("B");
        script("castle");
        dream.beginOrContinue(a);
        sessions.start(new DreamSession(b.getUniqueId(), new OriginalPosition("world", 0.5, 64, 0.5, 0f, 0f)));

        dream.beginOrContinue(b);
        assertEquals(0, teleportsOf(b), "resuming moves nobody");
        assertTrue(dream.isActive(b));

        trigger(b);
        clock.advance(1);

        assertEquals(List.of(spotOf("castle")), teleports.get(b));
        assertEquals(List.of("shared_dream_join"), reasonsOf(b));
        assertEquals(1, selections.size());
    }

    @Test
    void aJustResumedPlayerCanBeJoinedAtOnceByANewcomer() throws SQLException {
        sharedDreams(TpMode.TO_POINT, TransitionShare.ONE, TransitionShare.INDEPENDENT);
        Player b = player("B");
        UUID savedDreamOwner = b.getUniqueId();
        long savedDream = sessions.start(
                new DreamSession(savedDreamOwner, new OriginalPosition("world", 0.5, 64, 0.5, 0f, 0f), null, 1));
        visits.recordVisit(savedDreamOwner, idOf("church"), VisitReason.TIMER, savedDream);
        dream.beginOrContinue(b);                       // resumed: its last point is known from its visit

        Player a = player("A");
        dream.beginOrContinue(a);

        assertEquals(List.of(spotOf("church")), teleports.get(a));
        assertEquals(0, teleportsOf(b));
        assertEquals(0, selections.size());
    }

    @Test
    void withSharingOffEveryDreamStaysIndependent() throws SQLException {
        sharedDreams(false, TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.ALL, AllPointSelection.TRIGGERER, 1);
        Player a = player("A");
        Player b = player("B");
        script("castle", "church");
        dream.beginOrContinue(a);

        dream.beginOrContinue(b);

        assertEquals(List.of(spotOf("church")), teleports.get(b));
        assertEquals(2, selections.size());
    }

    /*
     * S asleep @ castle   M joined S   -> both have castle as their latest point (window 1)
     * S moves on to church (plain selection); M now triggers (on-trigger-tp: one)
     *    S's latest church, M's latest castle: apart   -> M joins S at church, S stays put
     *
     * before S moved on:  both castle: overlap  -> M gets a plain selection instead
     */

    @Test
    void oneMovesOnlyTheTriggererToASleeperWhoseRecentPointsAreApart() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ONE, TransitionShare.INDEPENDENT);
        Player s = player("S");
        Player m = player("M");
        script("castle");
        dream.beginOrContinue(s);
        dream.beginOrContinue(m);
        script("church");
        trigger(s);                                     // overlap with M (both castle): plain selection
        clock.advance(1);
        assertEquals(spotOf("church"), lastTeleportOf(s));
        int sleeperTeleports = teleportsOf(s);
        int selectionsSoFar = selections.size();

        trigger(m);
        clock.advance(1);

        assertEquals(spotOf("church"), lastTeleportOf(m));
        assertEquals(sleeperTeleports, teleportsOf(s), "only the triggerer moves");
        assertEquals(selectionsSoFar, selections.size(), "no plain selection was needed");
        assertEquals(Map.of(idOf("castle"), 1, idOf("church"), 1), visitsOf(m));
        assertEquals(List.of("shared_dream_join", "shared_dream_meet"), reasonsOf(m));
        assertEquals(List.of("join_eligibility", "interaction"), reasonsOf(s));
    }

    @Test
    void oneFallsBackToPlainSelectionWhenTheRecentPointsOverlap() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ONE, TransitionShare.INDEPENDENT);
        Player s = player("S");
        Player m = player("M");
        script("castle");
        dream.beginOrContinue(s);
        dream.beginOrContinue(m);
        script("bridge");

        trigger(m);
        clock.advance(1);

        assertEquals(spotOf("bridge"), lastTeleportOf(m));
        assertEquals(1, teleportsOf(s));
        assertEquals(List.of("shared_dream_join", "interaction"), reasonsOf(m));
    }

    /*
     * S1 @ church   S2 @ bridge   S3 @ tower     (all asleep, each apart from the others)
     * S1 triggers (on-trigger-tp: all)
     *    one of S2/S3 is the gathering place; it does not move, everybody else lands on it
     *
     * S1 @ castle   S2 @ castle                  (they overlap: nobody is apart)
     *    ONE fresh point is selected from S1's history and both go there
     *       selection exhausted -> only S1 leaves; S2 stays
     *       S3 is due to end    -> S3 leaves first and is not dragged along
     */

    @Test
    void allGathersEveryoneAtTheSleeperWhoIsApartFromThem() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        Player s3 = player("S3");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        dream.beginOrContinue(s3);
        script("church", "bridge", "tower");
        clock.advance(DUE_TICKS);                       // each timer moves its own player on, one point each
        assertEquals(spotOf("church"), lastTeleportOf(s1));
        assertEquals(spotOf("bridge"), lastTeleportOf(s2));
        assertEquals(spotOf("tower"), lastTeleportOf(s3));
        int selectionsSoFar = selections.size();

        trigger(s1);
        clock.advance(1);

        List<Player> staying = List.of(s2, s3).stream().filter(p -> teleportsOf(p) == 2).toList();
        assertEquals(1, staying.size(), "exactly one sleeper is the gathering place");
        Player target = staying.get(0);
        for (Player mover : List.of(s1, s2, s3)) {
            if (mover != target) {
                assertEquals(standing.get(target), lastTeleportOf(mover));
                assertEquals(3, teleportsOf(mover));
                assertEquals("shared_dream_gather", reasonsOf(mover).get(2));
            }
        }
        assertEquals(selectionsSoFar, selections.size(), "no plain selection was needed");
    }

    @Test
    void allWithNobodyApartMovesEveryoneToOneFreshPoint() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        script("church");
        int selectionsSoFar = selections.size();

        trigger(s1);
        clock.advance(1);

        assertEquals(selectionsSoFar + 1, selections.size(), "one point for everybody, not one each");
        assertEquals(spotOf("church"), lastTeleportOf(s1));
        assertEquals(spotOf("church"), lastTeleportOf(s2));
        assertEquals(Map.of(idOf("castle"), 1, idOf("church"), 1), visitsOf(s2));
        assertEquals(List.of("join_eligibility", "interaction"), reasonsOf(s1), "the triggerer's own transition");
        assertEquals(List.of("shared_dream_join", "shared_dream_all"), reasonsOf(s2), "moved by someone else's");
    }

    @Test
    void allPointIsChosenFromTheTriggerersHistoryOrFromEveryonesDependingOnTheOption() throws SQLException {
        for (AllPointSelection whose : AllPointSelection.values()) {
            tearDown();
            setUp();
            teleports.clear();
            standing.clear();
            selections.clear();
            sharedDreams(true, TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT, whose, 2);
            Player s1 = player("S1");
            Player s2 = player("S2");
            script("castle");
            dream.beginOrContinue(s1);
            dream.beginOrContinue(s2);
            script("church", "bridge");
            clock.advance(DUE_TICKS);                   // S1 -> church, S2 -> bridge: both still share castle
            script("tower");

            trigger(s1);
            clock.advance(1);

            Set<Long> expected = whose == AllPointSelection.TRIGGERER
                    ? Set.of(idOf("castle"), idOf("church"))
                    : Set.of(idOf("castle"), idOf("church"), idOf("bridge"));
            assertEquals(expected, selections.get(selections.size() - 1).visitedPointIds(), whose.name());
            assertEquals(spotOf("tower"), lastTeleportOf(s2), whose.name());
        }
    }

    @Test
    void allWithNothingLeftForTheTriggererEndsOnlyTheirDream() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);

        trigger(s1);                                    // the script is empty: nothing left to choose
        clock.advance(1);

        assertFalse(dream.isActive(s1));
        verify(exit, times(1)).finish(any(DreamContext.class));
        verify(exit).finish(argThat(context -> context.player() == s1));
        assertTrue(dream.isActive(s2));
        assertEquals(1, teleportsOf(s2), "the others stay where they are");
    }

    @Test
    void allDoesNotDragASleeperWhoseOwnDreamIsDueToEnd() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        Player s3 = player("S3");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        dream.beginOrContinue(s3);
        dueToEnd.add(s3);
        script("church");

        trigger(s1);
        clock.advance(1);

        assertFalse(dream.isActive(s3));
        verify(exit).finish(argThat(context -> context.player() == s3));
        verify(exit, never()).finish(argThat(context -> context.player() == s1 || context.player() == s2));
        assertEquals(1, teleportsOf(s3), "an ended dream is not moved on");
        assertEquals(spotOf("church"), lastTeleportOf(s1));
        assertEquals(spotOf("church"), lastTeleportOf(s2));
    }

    @Test
    void aPlayerWhoLeftIsNotPartOfAnAllTransition() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        Player gone = player("Gone");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        dream.beginOrContinue(gone);
        dream.onQuit(gone);
        when(gone.isOnline()).thenReturn(false);
        script("church");

        trigger(s1);
        clock.advance(1);

        assertEquals(spotOf("church"), lastTeleportOf(s2));
        assertEquals(1, teleportsOf(gone));
    }

    /*
     * S1 and S2 interact in the same tick (on-trigger-tp: all)
     *    the first one's transition replaces the second's: everybody moves exactly once, one point is selected
     */

    @Test
    void twoTriggersInTheSameTickMoveEveryoneOnlyOnce() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        script("church");
        int selectionsSoFar = selections.size();

        trigger(s1);
        trigger(s2);
        clock.advance(1);

        assertEquals(2, teleportsOf(s1));
        assertEquals(2, teleportsOf(s2));
        assertEquals(selectionsSoFar + 1, selections.size());
        assertTrue(dream.isActive(s1) && dream.isActive(s2));
        assertEquals(2, clock.pending(), "one fresh timer per player and nothing left over");
    }

    /*
     * one player asleep, on-trigger-tp: all and on-timer-tp: all -> there is nobody to share with: plain transitions,
     * and the visits say "interaction" / "timer", not "shared_dream_all"
     */

    @Test
    void aLonePlayerWithAllOnIsJustMovedOnByTheirOwnTriggerOrTimer() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.ALL);
        Player alone = player("Alone");
        script("castle", "church", "bridge");
        dream.beginOrContinue(alone);

        trigger(alone);
        clock.advance(1);
        clock.advance(DUE_TICKS);

        assertEquals(spotOf("bridge"), lastTeleportOf(alone));
        assertEquals(List.of("join_eligibility", "interaction", "timer"), reasonsOf(alone));
    }

    /*
     * max-visits 2 (global limit); S1 and S2 asleep with one visit each
     *    S1 triggers (all) -> S2 is moved too: a second visit that S2 did not trigger itself
     *    both timers run out -> both have reached the limit and end
     */

    @Test
    void visitsFromAnotherPlayersTriggerCountTowardsTheLimit() throws SQLException {
        maxVisits = 2;
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        script("church");

        trigger(s1);
        clock.advance(1);
        assertEquals(2, teleportsOf(s2));
        assertTrue(dream.isActive(s2));

        clock.advance(DUE_TICKS);

        assertFalse(dream.isActive(s2), "S2 reached the limit through S1's trigger");
        assertFalse(dream.isActive(s1));
        assertEquals(2, teleportsOf(s2));
    }

    /*
     * on-timer-tp: independent   S1's timer is due -> only S1 moves on; S2 keeps its own timer
     * on-timer-tp: all           S1's timer is due -> everybody moves together; S2's old timer is replaced
     */

    @Test
    void timersStayPerPlayerWhenTimerSharingIsIndependent() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ALL, TransitionShare.INDEPENDENT);
        Player s1 = player("S1");
        Player s2 = player("S2");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        script("church", "bridge");

        clock.advance(DUE_TICKS);

        assertEquals(spotOf("church"), lastTeleportOf(s1));
        assertEquals(spotOf("bridge"), lastTeleportOf(s2));
    }

    @Test
    void aDueTimerMovesEveryoneWhenTimerSharingIsAll() throws SQLException {
        sharedDreams(TpMode.TO_PLAYER, TransitionShare.ONE, TransitionShare.ALL);
        Player s1 = player("S1");
        Player s2 = player("S2");
        script("castle");
        dream.beginOrContinue(s1);
        dream.beginOrContinue(s2);
        script("church");
        int selectionsSoFar = selections.size();

        clock.advance(DUE_TICKS);

        assertEquals(spotOf("church"), lastTeleportOf(s1));
        assertEquals(spotOf("church"), lastTeleportOf(s2));
        assertEquals(selectionsSoFar + 1, selections.size(), "S2's own timer was replaced, not run as well");
        assertEquals(List.of("join_eligibility", "timer"), reasonsOf(s1));
        assertEquals(List.of("shared_dream_join", "shared_dream_all"), reasonsOf(s2));
        assertNotEquals(0, clock.pending());
    }
}
