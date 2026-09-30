package me.fulcanelly.dreamtp.dream;

import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.end.DreamEndCondition;
import me.fulcanelly.dreamtp.dream.exit.DreamExitStrategy;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.dream.selection.FiniteRandomPointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionResult;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionStrategy;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.teleport.TeleportOutcome;
import me.fulcanelly.dreamtp.teleport.TeleportSequence;
import me.fulcanelly.dreamtp.teleport.TeleportStrategy;

class DreamCoordinatorTest {

    private final DreamSessionRepository sessions = mock(DreamSessionRepository.class);
    private final ShowcasePointRepository points = mock(ShowcasePointRepository.class);
    private final PointVisitRepository visits = mock(PointVisitRepository.class);
    private final DreamExitStrategy exit = mock(DreamExitStrategy.class);
    private final TeleportStrategy teleport = mock(TeleportStrategy.class);
    private final DreamSchedule schedule = mock(DreamSchedule.class);
    private final PointSelectionStrategy selection = mock(PointSelectionStrategy.class);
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
        when(visits.visitCountsFor(id)).thenReturn(Map.of());
        when(teleport.teleport(any(), any(), any())).thenReturn(new TeleportSequence());
    }

    private DreamCoordinator coordinator(PointSelectionStrategy strategy, DreamEndCondition... conditions) {
        return new DreamCoordinator(
                sessions, points, visits, strategy, List.of(conditions), exit, teleport, schedule, server,
                Logger.getLogger("test"));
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
        DreamCoordinator coordinator = coordinator(selection, context -> true);

        coordinator.beginOrContinue(player);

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
        when(selection.select(any())).thenReturn(PointSelectionResult.exhausted());
        DreamCoordinator coordinator = coordinator(selection);

        coordinator.beginOrContinue(player);

        verify(exit).finish(any(DreamContext.class));
        verify(teleport, never()).teleport(any(), any(), any());
        verify(sessions).end(player.getUniqueId());
        assertFalse(coordinator.isActive(player));
    }

    @Test
    void zeroRegisteredPointsEndsTheDreamWithoutTeleportingOrCrashing() throws SQLException {
        when(points.findAll()).thenReturn(List.of());
        DreamCoordinator coordinator = coordinator(new FiniteRandomPointSelectionStrategy(new Random(1)));

        coordinator.beginOrContinue(player);

        verify(teleport, never()).teleport(any(), any(), any());
        verify(exit).finish(any(DreamContext.class));
        assertFalse(coordinator.isActive(player));
    }

    @Test
    void visitIsRecordedOnlyAfterSuccessfulFinalArrival() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            // The sequence is under way: nothing may be committed yet.
            verify(visits, never()).recordVisit(any(), anyLong());
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.ARRIVED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(visits).recordVisit(player.getUniqueId(), 1L);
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

        verify(visits, never()).recordVisit(any(), anyLong());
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

        verify(schedule).reset(eq(player), any(Runnable.class));
    }

    @Test
    void failedTeleportOfAnOnlinePlayerRetriesAfterAFreshInterval() throws SQLException {
        when(selection.select(any())).thenReturn(PointSelectionResult.point(castle));
        when(player.isOnline()).thenReturn(true);
        when(teleport.teleport(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<TeleportOutcome> onFinished = invocation.getArgument(2);
            onFinished.accept(TeleportOutcome.FAILED);
            return new TeleportSequence();
        });

        coordinator(selection).beginOrContinue(player);

        verify(schedule).reset(eq(player), any(Runnable.class));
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

        verify(schedule, never()).reset(any(), any());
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
        verify(schedule, never()).reset(any(), any());
    }
}
