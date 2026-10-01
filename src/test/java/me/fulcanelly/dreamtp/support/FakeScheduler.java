package me.fulcanelly.dreamtp.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

/** Virtual-time stand-in for the Bukkit scheduler: tests {@link #advance} ticks instead of sleeping. */
public final class FakeScheduler {

    private static final class Task {
        final long due;
        final long order;
        final Runnable runnable;
        boolean cancelled;

        Task(long due, long order, Runnable runnable) {
            this.due = due;
            this.order = order;
            this.runnable = runnable;
        }
    }

    private final Plugin plugin = mock(Plugin.class);
    private final List<Task> tasks = new ArrayList<>();
    private long now;
    private long counter;

    public FakeScheduler() {
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
            long delay = Math.max(1L, invocation.<Long>getArgument(2));
            Task task = new Task(now + delay, counter++, invocation.getArgument(1));
            tasks.add(task);
            BukkitTask handle = mock(BukkitTask.class);
            doAnswer(cancel -> task.cancelled = true).when(handle).cancel();
            return handle;
        });
    }

    public Plugin plugin() {
        return plugin;
    }

    /** Current virtual tick. */
    public long now() {
        return now;
    }

    /** Tasks that are still waiting to run. */
    public long pending() {
        return tasks.stream().filter(task -> !task.cancelled).count();
    }

    /** Runs everything due within the next {@code ticks} ticks, in due order, then lands exactly there. */
    public void advance(long ticks) {
        long target = now + ticks;
        while (true) {
            Task next = tasks.stream()
                    .filter(task -> !task.cancelled && task.due <= target)
                    .min(Comparator.<Task>comparingLong(task -> task.due).thenComparingLong(task -> task.order))
                    .orElse(null);
            if (next == null) {
                break;
            }
            tasks.remove(next);
            now = next.due;
            next.runnable.run();
        }
        now = target;
    }
}
