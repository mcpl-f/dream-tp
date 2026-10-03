package me.fulcanelly.dreamtp.dream.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;
import me.fulcanelly.dreamtp.dream.presentation.CountdownPresenter;

class DreamScheduleTest {

    /** One queued Bukkit task; {@code cancelled} is what a real scheduler would honour. */
    private static final class Queued {
        final long delay;
        final Runnable runnable;
        boolean cancelled;

        Queued(long delay, Runnable runnable) {
            this.delay = delay;
            this.runnable = runnable;
        }
    }

    private final List<Queued> queue = new ArrayList<>();
    private final CountdownPresenter presenter = mock(CountdownPresenter.class);
    private final Player player = mock(Player.class);
    private final List<String> fired = new ArrayList<>();

    private DreamSchedule schedule;

    @BeforeEach
    void setUp() {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
            Queued queued = new Queued(invocation.getArgument(2), invocation.getArgument(1));
            queue.add(queued);
            BukkitTask task = mock(BukkitTask.class);
            org.mockito.Mockito.doAnswer(cancel -> queued.cancelled = true).when(task).cancel();
            return task;
        });

        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);

        // interval 30s, countdown 3s, first delay 2s
        schedule = new DreamSchedule(plugin, new ScheduleSettings(2, 30, 3, ScheduleSettings.CountdownDisplay.CHAT),
                presenter);
    }

    /** Runs queued tasks in order like the server would, skipping cancelled ones unless told otherwise. */
    private void runAll(boolean honourCancellation) {
        while (!queue.isEmpty()) {
            Queued next = queue.remove(0);
            if (!next.cancelled || !honourCancellation) {
                next.runnable.run();
            }
        }
    }

    private void runAll() {
        runAll(true);
    }

    @Test
    void resetWaitsTheIntervalThenCountsDownThenRunsTheActionOnce() {
        schedule.reset(player, VisitProgress.none(), () -> fired.add("next"));

        assertEquals(1, queue.size());
        assertEquals(30 * 20L, queue.get(0).delay);
        assertTrue(fired.isEmpty());

        runAll();

        InOrder order = inOrder(presenter);
        order.verify(presenter).show(player, 3, VisitProgress.none());
        order.verify(presenter).show(player, 2, VisitProgress.none());
        order.verify(presenter).show(player, 1, VisitProgress.none());
        assertEquals(List.of("next"), fired);
    }

    @Test
    void countdownIsSkippedWhenConfiguredAsZero() {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
            queue.add(new Queued(invocation.getArgument(2), invocation.getArgument(1)));
            return mock(BukkitTask.class);
        });
        var noCountdown = new DreamSchedule(
                plugin, new ScheduleSettings(2, 30, 0, ScheduleSettings.CountdownDisplay.CHAT), presenter);

        noCountdown.reset(player, VisitProgress.none(), () -> fired.add("next"));
        runAll();

        assertEquals(List.of("next"), fired);
        verify(presenter, never()).show(any(), anyLong(), any());
    }

    @Test
    void initialCountdownShowsEverySecondThenRunsTheAction() {
        schedule.initialCountdown(player, VisitProgress.none(), () -> fired.add("first"));
        runAll();

        verify(presenter).show(player, 2, VisitProgress.none());
        verify(presenter).show(player, 1, VisitProgress.none());
        assertEquals(List.of("first"), fired);
    }

    @Test
    void successfulArrivalResetsTheTimerSoTheOldOneNeverFires() {
        schedule.reset(player, VisitProgress.none(), () -> fired.add("old"));
        schedule.reset(player, VisitProgress.none(), () -> fired.add("fresh"));

        runAll();

        assertEquals(List.of("fresh"), fired);
    }

    @Test
    void interactionCancelsTheOldTimer() {
        schedule.reset(player, VisitProgress.none(), () -> fired.add("timer"));

        assertTrue(schedule.triggerNow(player, () -> fired.add("interaction")));
        runAll();

        assertEquals(List.of("interaction"), fired);
    }

    @Test
    void interactionDuringCountdownPreemptsIt() {
        schedule.reset(player, VisitProgress.none(), () -> fired.add("timer"));
        queue.remove(0).runnable.run();          // interval elapsed: countdown shows 3
        verify(presenter).show(player, 3, VisitProgress.none());

        assertTrue(schedule.triggerNow(player, () -> fired.add("interaction")));
        runAll();

        assertEquals(List.of("interaction"), fired);
        verify(presenter, never()).show(player, 2, VisitProgress.none());
        verify(presenter, never()).show(player, 1, VisitProgress.none());
    }

    @Test
    void cancelledOldTaskNeverFiresEvenIfBukkitStillRunsIt() {
        schedule.reset(player, VisitProgress.none(), () -> fired.add("old"));
        schedule.triggerNow(player, () -> fired.add("new"));

        runAll(false);   // pretend the scheduler ignores cancellation

        assertEquals(List.of("new"), fired);
    }

    @Test
    void cancelledCountdownStepNeverFiresEvenIfStillQueued() {
        schedule.reset(player, VisitProgress.none(), () -> fired.add("timer"));
        queue.remove(0).runnable.run();          // countdown step queued
        schedule.cancel(player);

        runAll(false);

        assertTrue(fired.isEmpty());
        verify(presenter, never()).show(player, 2, VisitProgress.none());
    }

    @Test
    void repeatedTriggersInTheSameTickCollapseIntoOne() {
        assertTrue(schedule.triggerNow(player, () -> fired.add("first")));
        assertFalse(schedule.triggerNow(player, () -> fired.add("second")));

        runAll();

        assertEquals(List.of("first"), fired);
    }

    @Test
    void canTriggerAgainOnceTheQueuedTransitionRan() {
        schedule.triggerNow(player, () -> fired.add("first"));
        runAll();

        assertTrue(schedule.triggerNow(player, () -> fired.add("second")));
        runAll();

        assertEquals(List.of("first", "second"), fired);
    }

    @Test
    void countdownStopsWhenThePlayerLeaves() {
        schedule.reset(player, VisitProgress.none(), () -> fired.add("timer"));
        queue.remove(0).runnable.run();
        when(player.isOnline()).thenReturn(false);

        runAll();

        assertTrue(fired.isEmpty());
    }

    @Test
    void cancelAllStopsEveryPlayersPendingWork() {
        Player other = mock(Player.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(other.isOnline()).thenReturn(true);
        schedule.reset(player, VisitProgress.none(), () -> fired.add("a"));
        schedule.reset(other, VisitProgress.none(), () -> fired.add("b"));

        schedule.cancelAll();
        runAll(false);

        assertTrue(fired.isEmpty());
    }
}
