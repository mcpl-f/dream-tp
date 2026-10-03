package me.fulcanelly.dreamtp.dream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.dream.SharedDreams;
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
import me.fulcanelly.dreamtp.dream.selection.FinitePointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionResult;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.teleport.TeleportOutcome;
import me.fulcanelly.dreamtp.teleport.TeleportSequence;
import me.fulcanelly.dreamtp.teleport.TeleportStrategy;

class DreamCoordinatorTest {

    private final DreamSessionRepository sessions = mock(DreamSessionRepository.class);
    private final ShowcasePointRepository points = mock(ShowcasePointRepository.class);
    private final PointVisitRepository visits = mock(PointVisitRepository.class);
    private final DreamExitAction exit = mock(DreamExitAction.class);
    private final TeleportStrategy teleport = mock(TeleportStrategy.class);
    private final DreamSchedule schedule = mock(DreamSchedule.class);
    private final PointSelectionStrategy selection = mock(PointSelectionStrategy.class);
    private final NewcomerWaveRepository completedWaves = mock(NewcomerWaveRepository.class);
    private final PlayerEligibilityStrategy eligibility = mock(PlayerEligibilityStrategy.class);
    private NewcomerWaves waves = new NewcomerWaves(new NewcomerSettings(List.of()));
    private final Server server = mock(Server.class);
    private final World world = mock(World.class);
    private final Player player = mock(Player.class);

    private final ShowcasePoint castle = new ShowcasePoint(1, "castle", null, "world", 10.5, 70, -4.25, 33f, 5f);

    @BeforeEach
    void setUp() throws SQLException {
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(player.getLocation()).thenReturn(new Location(world, 0, 64, 0, 0f, 0f));
        when(world.getName()).thenReturn("world");
        when(server.getWorld("world")).thenReturn(world);
        when(points.findAll()).thenReturn(List.of(castle));
        when(teleport.teleport(any(), any(), any())).thenReturn(new TeleportSequence());
    }

    /** The player left an unfinished dream behind (durable), so beginOrContinue resumes it. */
    private DreamSession saveDream() throws SQLException {
        DreamSession saved = new DreamSession(player.getUniqueId(), new OriginalPosition("world", 1, 65, 2, 0f, 0f));
        saved.markCommitted();
        saved.setId(7L);                                // as the repository gives a durable dream
        when(sessions.findActive(player.getUniqueId())).thenReturn(Optional.of(saved));
        return saved;
    }

    private DreamCoordinator coordinator(PointSelectionStrategy strategy, DreamEndCondition... conditions) {
        return new DreamCoordinator(
                sessions, points, visits, completedWaves, waves, List.of(eligibility), strategy,
                new SharedDreams(SharedDreamsSettings.disabled(), visits, new Random()),
                List.of(conditions), new VisitLimitEndCondition(waves, 0, false), exit, teleport, schedule, server,
                Logger.getLogger("test"));
    }

    /**
     * The player rejoined a saved dream and its timer ran out: the dream is resumed (which teleports nothing), then
     * what the timer was set to do is run.
     */
    private void resumeAndLetTheTimerRun(DreamCoordinator coordinator) throws SQLException {
        coordinator.beginOrContinue(player);
        ArgumentCaptor<Runnable> timer = ArgumentCaptor.forClass(Runnable.class);
        verify(schedule).reset(eq(player), any(), timer.capture());
        timer.getValue().run();
    }

    @Test
    void selectedPointIsTeleportedToExactlyAndDreamStaysActive() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        verify(teleport).teleport(eq(player), eq(new Location(world, 10.5, 70, -4.25, 33f, 5f)), any());
        verify(exit, never()).finish(any());
        assertTrue(coordinator.isActive(player));
    }

    @Test
    void matchedEndConditionExitsWithoutConsultingSelectionOrTeleporting() throws SQLException {
        saveDream();
        DreamCoordinator coordinator = coordinator(selection, context -> true);

        resumeAndLetTheTimerRun(coordinator);

        verify(exit).finish(any(DreamContext.class));
        verify(selection, never()).select(any());
        verify(teleport, never()).teleport(any(), any(), any());
        verify(sessions).end(player.getUniqueId());
        assertFalse(coordinator.isActive(player));
    }

    @Test
    void unmatchedEndConditionDoesNotStopTheDream() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));

        coordinator(selection, context -> false).beginOrContinue(player);

        verify(teleport).teleport(any(), any(), any());
        verify(exit, never()).finish(any());
    }

    @Test
    void exhaustedSelectionEndsTheDreamCleanly() throws SQLException {
        saveDream();
        when(selection.select(any())).thenReturn(PointSelectionResult.exhausted());
        DreamCoordinator coordinator = coordinator(selection);

        resumeAndLetTheTimerRun(coordinator);

        verify(exit).finish(any(DreamContext.class));
        verify(teleport, never()).teleport(any(), any(), any());
        verify(sessions).end(player.getUniqueId());
        assertFalse(coordinator.isActive(player));
    }

    @Test
    void aDreamThatNeverArrivedAnywhereEndsWithoutExitOrPersistence() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.exhausted());
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        verify(exit, never()).finish(any());
        verify(sessions, never()).start(any());
        verify(sessions, never()).end(any());
        assertFalse(coordinator.isActive(player));
    }

    @Test
    void zeroRegisteredPointsEndsTheDreamWithoutTeleportingOrCrashing() throws SQLException {
        when(points.findAll()).thenReturn(List.of());
        DreamCoordinator coordinator = coordinator(new FinitePointSelectionStrategy(true, new Random(1)));

        coordinator.beginOrContinue(player);

        verify(teleport, never()).teleport(any(), any(), any());
        verify(exit, never()).finish(any());
        verify(sessions, never()).start(any());
        assertFalse(coordinator.isActive(player));
    }

    @Test
    void visitIsRecordedOnlyAfterSuccessfulFinalArrival() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            // The sequence is under way: nothing may be committed yet.
            verify(visits, never()).recordVisit(any(), anyLong(), any(), anyLong());
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.ARRIVED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(visits).recordVisit(eq(player.getUniqueId()), eq(1L), eq(VisitReason.JOIN_ELIGIBILITY), anyLong());
    }

    @Test
    void failedTeleportRecordsNoVisit() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.FAILED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(visits, never()).recordVisit(any(), anyLong(), any(), anyLong());
    }

    @Test
    void newTransitionCancelsThePreviousPendingTeleport() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        var first = mock(TeleportSequence.class);
        when(first.isActive()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenReturn(first, new TeleportSequence());
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);
        coordinator.beginOrContinue(player);

        verify(first).cancel();
    }

    @Test
    void endingTheDreamCancelsAPendingTeleport() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        var pending = mock(TeleportSequence.class);
        when(pending.isActive()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenReturn(pending);
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);
        coordinator.endSession(player);

        verify(pending).cancel();
    }

    @Test
    void successfulArrivalStartsAFreshInterval() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(player.isOnline()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.ARRIVED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(schedule).reset(eq(player), any(), any(Runnable.class));
    }

    @Test
    void failedTeleportOfAnEstablishedDreamRetriesAfterAFreshInterval() throws SQLException {
        saveDream();
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(player.isOnline()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.FAILED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(schedule).reset(eq(player), any(), any(Runnable.class));
    }

    @Test
    void offlinePlayerGetsNoNewTimer() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(player.isOnline()).thenReturn(false);
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.FAILED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(schedule, never()).reset(any(), any(), any());
    }

    @Test
    void everyTransitionCancelsTheOldTimerFirst() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));

        coordinator(selection).beginOrContinue(player);

        verify(schedule).cancel(player);
    }

    @Test
    void interruptWithoutADreamDoesNothing() {
        DreamCoordinator coordinator = coordinator(selection);

        assertFalse(coordinator.interrupt(player));

        verify(schedule, never()).triggerNow(any(), any());
    }

    @Test
    void interruptQueuesAnImmediateTransitionThatMovesThePlayerOn() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(schedule.triggerNow(any(), any())).thenAnswer(invocation -> {
            ((Runnable) invocation.getArgument(1)).run();
            return true;
        });
        DreamCoordinator coordinator = coordinator(selection);
        coordinator.beginOrContinue(player);

        assertTrue(coordinator.interrupt(player));

        verify(teleport, org.mockito.Mockito.times(2)).teleport(eq(player), any(), any());
    }

    @Test
    void interruptReportsWhenATransitionIsAlreadyQueued() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(schedule.triggerNow(any(), any())).thenReturn(false);
        DreamCoordinator coordinator = coordinator(selection);
        coordinator.beginOrContinue(player);

        assertFalse(coordinator.interrupt(player));
    }

    @Test
    void endingTheDreamCancelsTheTimer() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.exhausted());

        coordinator(selection).beginOrContinue(player);

        verify(schedule, org.mockito.Mockito.atLeastOnce()).cancel(player);
        verify(schedule, never()).reset(any(), any(), any());
    }

    private void teleportAnswers(TeleportOutcome outcome) {
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(outcome);
            return new TeleportSequence();
        });
    }

    @Test
    void freshDreamBecomesDurableOnlyWhenTheFirstTeleportArrives() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(player.isOnline()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            verify(sessions, never()).start(any());   // still in flight: nothing durable yet
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.ARRIVED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(sessions).start(any());
    }

    @Test
    void failedFirstTeleportDropsTheFreshDreamWithoutPersistingOrRetrying() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(player.isOnline()).thenReturn(true);
        teleportAnswers(TeleportOutcome.FAILED);
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        assertFalse(coordinator.isActive(player));
        verify(sessions, never()).start(any());
        verify(visits, never()).recordVisit(any(), anyLong(), any(), anyLong());
        verify(schedule, never()).reset(any(), any(), any());
    }

    @Test
    void pointInAMissingWorldDropsAFreshDreamInsteadOfLeavingItStuck() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(server.getWorld("world")).thenReturn(null);
        when(player.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        assertFalse(coordinator.isActive(player));
        verify(teleport, never()).teleport(any(), any(), any());
    }

    @Test
    void pointInAMissingWorldRetriesLaterForAnEstablishedDream() throws SQLException {
        saveDream();
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(server.getWorld("world")).thenReturn(null);
        when(player.isOnline()).thenReturn(true);
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        assertTrue(coordinator.isActive(player));
        verify(schedule).reset(eq(player), any(), any(Runnable.class));
    }

    @Test
    void rejoiningResumesTheSavedDreamWithoutTeleportingAndStartsItsTimer() throws SQLException {
        saveDream();
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        assertTrue(coordinator.isActive(player));
        verify(teleport, never()).teleport(any(), any(), any());
        verify(selection, never()).select(any());
        verify(schedule).reset(eq(player), eq(VisitProgress.none()), any(Runnable.class));
        verify(sessions, never()).start(any());
    }

    @Test
    void aResumedDreamKnowsItsLastPointFromItsVisitsAndStillCountsAsEntering() throws SQLException {
        DreamSession saved = saveDream();
        when(visits.recentVisits(7L, 1)).thenReturn(List.of(new PointVisit(1L, 1_000L)));

        coordinator(selection).beginOrContinue(player);

        assertEquals(1L, saved.getLastPointId());
        assertTrue(saved.isEntering(), "its first transition is still an entry");
    }

    @Test
    void quittingCancelsLiveWorkButKeepsTheDurableDream() throws SQLException {
        saveDream();
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        var pending = mock(TeleportSequence.class);
        when(pending.isActive()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenReturn(pending);
        DreamCoordinator coordinator = coordinator(selection);
        resumeAndLetTheTimerRun(coordinator);

        coordinator.onQuit(player);

        verify(pending).cancel();
        verify(schedule, org.mockito.Mockito.atLeastOnce()).cancel(player);
        assertFalse(coordinator.isActive(player));
        verify(sessions, never()).end(any());
        verify(exit, never()).finish(any());
    }

    @Test
    void anArrivalThatCompletesAfterTheQuitCommitsNothing() throws SQLException {
        saveDream();
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        var callback = new java.util.concurrent.atomic.AtomicReference<Consumer<TeleportOutcome>>();
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            callback.set(invocation.getArgument(2));
            return new TeleportSequence();
        });
        DreamCoordinator coordinator = coordinator(selection);
        resumeAndLetTheTimerRun(coordinator);
        org.mockito.Mockito.clearInvocations(schedule);

        coordinator.onQuit(player);
        callback.get().accept(TeleportOutcome.ARRIVED);

        verify(visits, never()).recordVisit(any(), anyLong(), any(), anyLong());
        verify(schedule, never()).reset(any(), any(), any());
    }

    @Test
    void shutdownCancelsEveryPendingTeleportAndForgetsLiveState() throws SQLException {
        saveDream();
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        var pending = mock(TeleportSequence.class);
        when(pending.isActive()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenReturn(pending);
        DreamCoordinator coordinator = coordinator(selection);
        resumeAndLetTheTimerRun(coordinator);

        coordinator.shutdown();

        verify(pending).cancel();
        assertFalse(coordinator.isActive(player));
        verify(sessions, never()).end(any());
    }

    /*
     * A joining player:
     *
     *   saved dream            -> resume it at once (even if no longer eligible): nothing is teleported,
     *                             its regular timer starts
     *   no dream, eligible     -> countdown -> new dream
     *   no dream, not eligible -> nothing
     */

    @Test
    void eligiblePlayerGetsTheInitialCountdown() {
        when(eligibility.isEligible(player)).thenReturn(true);

        coordinator(selection).onJoin(player);

        verify(schedule).initialCountdown(eq(player), eq(VisitProgress.none()), any(Runnable.class));
    }

    @Test
    void ineligiblePlayerWithoutASavedDreamIsLeftAlone() {
        when(eligibility.isEligible(player)).thenReturn(false);

        coordinator(selection).onJoin(player);

        verify(schedule, never()).initialCountdown(any(), any(), any());
    }

    @Test
    void playerWhoQuitMidDreamResumesEvenIfNoLongerEligible() throws SQLException {
        saveDream();
        when(eligibility.isEligible(player)).thenReturn(false);

        DreamCoordinator coordinator = coordinator(selection);

        coordinator.onJoin(player);

        assertTrue(coordinator.isActive(player));
        verify(schedule).reset(eq(player), any(), any(Runnable.class));
        verify(schedule, never()).initialCountdown(any(), any(), any());
        verify(teleport, never()).teleport(any(), any(), any());
    }

    @Test
    void aFailedSavedDreamLookupFallsBackToEligibility() throws SQLException {
        when(sessions.findActive(player.getUniqueId())).thenThrow(new SQLException("db down"));
        when(eligibility.isEligible(player)).thenReturn(true);

        coordinator(selection).onJoin(player);

        verify(schedule).initialCountdown(eq(player), any(), any(Runnable.class));
    }

    /*
     * Newcomer waves (intro: 0m, 2 visits / second: 3m, 3 visits / third: 10m, 3 visits):
     *
     *   join -> wait until the first not completed wave is due -> countdown -> wave dream
     *        -> visits reached -> exit, wave stored as completed
     *        -> wait until the next wave is due -> ...
     */

    private static NewcomerWaves threeWaves() {
        return new NewcomerWaves(new NewcomerSettings(List.of(
                new NewcomerSettings.Wave(0, 2),
                new NewcomerSettings.Wave(3 * 60, 3),
                new NewcomerSettings.Wave(10 * 60, 3))));
    }

    private static final long TICKS_PER_MINUTE = 20L * 60L;

    private void playedMinutes(int minutes) {
        when(player.getStatistic(Statistic.PLAY_ONE_MINUTE)).thenReturn((int) (minutes * TICKS_PER_MINUTE));
    }

    private DreamSession saveWaveDream(int waveIndex, int visitsDone) throws SQLException {
        DreamSession saved = new DreamSession(
                player.getUniqueId(), new OriginalPosition("world", 1, 65, 2, 0f, 0f), waveIndex, visitsDone);
        saved.markCommitted();
        saved.setId(7L);                                // as the repository gives a durable dream
        when(sessions.findActive(player.getUniqueId())).thenReturn(Optional.of(saved));
        return saved;
    }

    @Test
    void newPlayerWaitsForTheFirstWaveWhichIsDueAtOnce() {
        waves = threeWaves();
        playedMinutes(0);

        coordinator(selection).onJoin(player);

        verify(schedule).waitThenCountdown(eq(player), eq(0L), eq(new VisitProgress(1, 2)), any(Runnable.class));
        verify(schedule, never()).initialCountdown(any(), any(), any());
    }

    @Test
    void playerBetweenWavesWaitsOnlyForTheRestOfThePlaytime() throws SQLException {
        waves = threeWaves();
        playedMinutes(1);
        when(completedWaves.completedBy(player.getUniqueId())).thenReturn(Set.of(0));

        coordinator(selection).onJoin(player);

        long twoMinutesLeft = 2 * TICKS_PER_MINUTE;
        verify(schedule).waitThenCountdown(
                eq(player), eq(twoMinutesLeft), eq(new VisitProgress(1, 3)), any(Runnable.class));
    }

    @Test
    void playerWhoCompletedEveryWaveIsNeverDreamedAgain() throws SQLException {
        waves = threeWaves();
        playedMinutes(30);
        when(completedWaves.completedBy(player.getUniqueId())).thenReturn(Set.of(0, 1, 2));

        coordinator(selection).onJoin(player);

        verify(schedule, never()).waitThenCountdown(any(), anyLong(), any(), any());
        verify(schedule, never()).initialCountdown(any(), any(), any());
    }

    /*
     * playtime = 11m, intro = done, second = pending, third = pending
     *    -> start second
     */

    @Test
    void aMissedWaveIsShownBeforeALaterOne() throws SQLException {
        waves = threeWaves();
        playedMinutes(11);
        when(completedWaves.completedBy(player.getUniqueId())).thenReturn(Set.of(0));
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        teleportAnswers(TeleportOutcome.ARRIVED);
        when(player.isOnline()).thenReturn(true);

        coordinator(selection).beginOrContinue(player);

        ArgumentCaptor<DreamSession> started = ArgumentCaptor.forClass(DreamSession.class);
        verify(sessions).start(started.capture());
        assertEquals(1, started.getValue().getNewcomerWaveIndex());
    }

    @Test
    void aDreamWithoutWavesIsNotANewcomerWave() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        teleportAnswers(TeleportOutcome.ARRIVED);
        when(player.isOnline()).thenReturn(true);
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        ArgumentCaptor<DreamSession> started = ArgumentCaptor.forClass(DreamSession.class);
        verify(sessions).start(started.capture());
        assertNull(started.getValue().getNewcomerWaveIndex());
        assertEquals(VisitProgress.none(), coordinator.progress(player));
    }

    @Test
    void noWaveDueYetStartsNoDreamAndKeepsWaiting() throws SQLException {
        waves = threeWaves();
        playedMinutes(1);
        when(completedWaves.completedBy(player.getUniqueId())).thenReturn(Set.of(0));
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        assertFalse(coordinator.isActive(player));
        verify(teleport, never()).teleport(any(), any(), any());
        verify(schedule).waitThenCountdown(eq(player), eq(2 * TICKS_PER_MINUTE), any(), any(Runnable.class));
    }

    /*
     * intro (2 visits): arrive 1 -> arrive 2 -> next point asked -> limit reached -> exit
     */

    @Test
    void everyArrivalIsCountedAndShownAsVisitXOfY() throws SQLException {
        waves = threeWaves();
        saveWaveDream(0, 1);
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        teleportAnswers(TeleportOutcome.ARRIVED);
        when(player.isOnline()).thenReturn(true);

        resumeAndLetTheTimerRun(coordinator(selection, new VisitLimitEndCondition(waves, 0, false)));

        verify(sessions).recordArrival(player.getUniqueId());
        verify(schedule).reset(eq(player), eq(new VisitProgress(2, 2)), any(Runnable.class));
    }

    @Test
    void waveEndsAfterItsVisitsAndIsStoredAsCompleted() throws SQLException {
        waves = threeWaves();
        saveWaveDream(0, 2);
        when(player.isOnline()).thenReturn(true);
        playedMinutes(1);
        when(completedWaves.completedBy(player.getUniqueId())).thenReturn(Set.of(0));
        DreamCoordinator coordinator = coordinator(selection, new VisitLimitEndCondition(waves, 0, false));

        resumeAndLetTheTimerRun(coordinator);

        verify(teleport, never()).teleport(any(), any(), any());
        verify(exit).finish(any(DreamContext.class));
        verify(completedWaves).markCompleted(player.getUniqueId(), 0);
        verify(sessions).end(player.getUniqueId());
        assertFalse(coordinator.isActive(player));
        // ...and the player now plays normally until "second" (3m) is due.
        verify(schedule).waitThenCountdown(
                eq(player), eq(2 * TICKS_PER_MINUTE), eq(new VisitProgress(1, 3)), any(Runnable.class));
    }

    @Test
    void waveWithFewerVisitsDoneKeepsGoing() throws SQLException {
        waves = threeWaves();
        saveWaveDream(1, 2);        // "second" wants 3 visits
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));

        resumeAndLetTheTimerRun(coordinator(selection, new VisitLimitEndCondition(waves, 0, false)));

        verify(teleport).teleport(eq(player), any(), any());
        verify(completedWaves, never()).markCompleted(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void aWaveThatNeverArrivedIsNotCompletedAndDoesNotRetryInALoop() throws SQLException {
        waves = threeWaves();
        playedMinutes(0);
        when(player.isOnline()).thenReturn(true);
        when(selection.select(any())).thenReturn(PointSelectionResult.exhausted());

        coordinator(selection).beginOrContinue(player);

        verify(completedWaves, never()).markCompleted(any(), org.mockito.ArgumentMatchers.anyInt());
        verify(schedule, never()).waitThenCountdown(any(), anyLong(), any(), any());
    }

    @Test
    void rejoiningAWaveMidWayResumesItWithItsVisitCount() throws SQLException {
        waves = threeWaves();
        saveWaveDream(1, 2);

        coordinator(selection).onJoin(player);

        verify(schedule).reset(eq(player), eq(new VisitProgress(2, 3)), any(Runnable.class));
    }

    @Test
    void chatLinesOfAWaveCarryTheVisitCounter() throws SQLException {
        waves = threeWaves();
        saveWaveDream(1, 2);
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        assertEquals(new VisitProgress(2, 3), coordinator.progress(player));
        assertEquals("(2/3): Wake up.", coordinator.progress(player).prefixed("Wake up."));
    }

    /*
     * a join with several ways on (waves first, then first-join/playtime):
     *
     *   saved dream           -> resume it
     *   wave still pending    -> wait for it
     *   no wave left, eligible -> new plain dream
     */

    @Test
    void waveIsAwaitedBeforeJoinEligibilityIsConsulted() {
        waves = threeWaves();
        playedMinutes(0);
        when(eligibility.isEligible(player)).thenReturn(true);

        coordinator(selection).onJoin(player);

        verify(schedule).waitThenCountdown(eq(player), eq(0L), any(), any(Runnable.class));
        verify(schedule, never()).initialCountdown(any(), any(), any());
    }

    @Test
    void afterTheLastWaveJoinEligibilityDecides() throws SQLException {
        waves = threeWaves();
        playedMinutes(30);
        when(completedWaves.completedBy(player.getUniqueId())).thenReturn(Set.of(0, 1, 2));
        when(eligibility.isEligible(player)).thenReturn(true);

        coordinator(selection).onJoin(player);

        verify(schedule).initialCountdown(eq(player), eq(VisitProgress.none()), any(Runnable.class));
    }

    /*
     * bed bounces done
     *    -> at once (next tick, no countdown) -> manual dream (newcomer_wave_index = null, no visit counter)
     *    -> ends -> not stored as a wave -> the player goes back to waiting for the next wave
     *
     * already dreaming (running or saved) -> ignored
     */

    private Runnable manualStartAction() {
        ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
        verify(schedule).triggerNow(eq(player), action.capture());
        return action.getValue();
    }

    @Test
    void manualEntryStartsAtOnceWithoutACountdownAndIsNotANewcomerWave() throws SQLException {
        waves = threeWaves();           // a wave is due right now, yet this one must not be it
        playedMinutes(0);
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        teleportAnswers(TeleportOutcome.ARRIVED);
        when(player.isOnline()).thenReturn(true);
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginManual(player);
        verify(schedule, never()).initialCountdown(any(), any(), any());
        manualStartAction().run();

        ArgumentCaptor<DreamSession> started = ArgumentCaptor.forClass(DreamSession.class);
        verify(sessions).start(started.capture());
        assertNull(started.getValue().getNewcomerWaveIndex());
        assertEquals(VisitProgress.none(), coordinator.progress(player));
    }

    @Test
    void manualEntryIsIgnoredWhileTheDreamIsRunning() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        DreamCoordinator coordinator = coordinator(selection);
        coordinator.beginOrContinue(player);

        coordinator.beginManual(player);

        verify(schedule, never()).triggerNow(any(), any());
    }

    @Test
    void manualEntryAnswersWhetherItWasAccepted() throws SQLException {
        when(schedule.triggerNow(any(), any())).thenReturn(true);
        DreamCoordinator coordinator = coordinator(selection);

        assertTrue(coordinator.beginManual(player));

        saveDream();
        assertFalse(coordinator(selection).beginManual(player), "a saved dream is not replaced");
    }

    @Test
    void leavingIsIgnoredWithoutALiveDream() throws SQLException {
        coordinator(selection).leave(player);

        verify(schedule, never()).triggerNow(any(), any());
    }

    @Test
    void manualEntryIsIgnoredWhileADreamIsSaved() throws SQLException {
        saveDream();

        coordinator(selection).beginManual(player);

        verify(schedule, never()).triggerNow(any(), any());
    }

    @Test
    void endingAManualDreamStoresNoWaveAndResumesWaitingForTheNextOne() throws SQLException {
        waves = threeWaves();
        playedMinutes(1);
        saveDream();                    // a plain (manual) dream, not a wave
        when(player.isOnline()).thenReturn(true);
        when(completedWaves.completedBy(player.getUniqueId())).thenReturn(Set.of(0));

        resumeAndLetTheTimerRun(coordinator(selection, context -> true));

        verify(completedWaves, never()).markCompleted(any(), org.mockito.ArgumentMatchers.anyInt());
        verify(schedule).waitThenCountdown(eq(player), eq(2 * TICKS_PER_MINUTE), any(), any(Runnable.class));
    }
}
