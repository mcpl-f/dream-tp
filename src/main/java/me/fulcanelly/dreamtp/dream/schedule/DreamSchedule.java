package me.fulcanelly.dreamtp.dream.schedule;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;
import me.fulcanelly.dreamtp.dream.presentation.CountdownPresenter;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns each player's transient timer/countdown work. At most one run per player is live; starting
 * another cancels the old one, and a cancelled run never fires its action, even if the Bukkit task
 * were somehow still queued.
 *
 * <pre>
 * reset(player, progress, action):             next-point-interval-seconds -> countdown-seconds (shown) -> action
 * waitThenCountdown(player, delay, progress, action):  delay -> first-enter-delay-seconds (shown) -> action
 * triggerNow(player, action):                   (cancels everything) -> next tick -> action
 * </pre>
 *
 * The action decides what happens when the run is due (the coordinator moves the player on).
 * The progress only decorates the chat line of the countdown (see {@link VisitProgress}).
 */
@RequiredArgsConstructor
public final class DreamSchedule {

    private static final long TICKS_PER_SECOND = 20L;

    private final Plugin plugin;
    private final ScheduleSettings settings;
    private final CountdownPresenter presenter;

    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

    /** Count down {@code first-enter-delay-seconds} (used after join), then run the action. */
    public void initialCountdown(Player player, VisitProgress progress, Runnable action) {
        Run run = register(player, false, progress);
        countdown(run, player, settings.firstEnterDelaySeconds(), action);
    }

    /** Like {@link #initialCountdown}, after waiting {@code delayTicks} (e.g. until the next newcomer wave is due). */
    public void waitThenCountdown(Player player, long delayTicks, VisitProgress progress, Runnable action) {
        if (delayTicks <= 0) {
            initialCountdown(player, progress, action);
            return;
        }
        Run run = register(player, false, progress);
        run.task = plugin.getServer().getScheduler().runTaskLater(
                plugin, () -> countdown(run, player, settings.firstEnterDelaySeconds(), action), delayTicks);
    }

    /** Starts a fresh interval (call after every successful arrival): wait, count down, then run the action. */
    public void reset(Player player, VisitProgress progress, Runnable action) {
        Run run = register(player, false, progress);
        run.task = plugin.getServer().getScheduler().runTaskLater(
                plugin,
                () -> countdown(run, player, settings.countdownSeconds(), action),
                settings.nextPointIntervalSeconds() * TICKS_PER_SECOND);
    }

    /**
     * Skips any timer/countdown and runs the action on the next tick (deferred so the triggering event
     * finishes first). Returns false, doing nothing, if an immediate run is already queued for this
     * player - several events from one action therefore trigger exactly once.
     */
    public boolean triggerNow(Player player, Runnable action) {
        Run queued = runs.get(player.getUniqueId());
        if (queued != null && queued.immediate) {
            return false;
        }

        Run run = register(player, true, VisitProgress.none());
        run.task = plugin.getServer().getScheduler().runTaskLater(plugin, () -> fire(run, player, action), 1L);
        return true;
    }

    public void cancel(Player player) {
        Run run = runs.remove(player.getUniqueId());
        if (run != null) {
            run.cancel();
        }
    }

    public void cancelAll() {
        runs.values().forEach(Run::cancel);
        runs.clear();
    }

    // Replaces (and cancels) whatever this player had pending.
    private Run register(Player player, boolean immediate, VisitProgress progress) {
        Run run = new Run(immediate, progress);
        Run previous = runs.put(player.getUniqueId(), run);
        if (previous != null) {
            previous.cancel();
        }
        return run;
    }

    private void countdown(Run run, Player player, int secondsRemaining, Runnable action) {
        if (run.cancelled) {
            return;
        }
        if (!player.isOnline()) {
            runs.remove(player.getUniqueId(), run);
            return;
        }
        if (secondsRemaining <= 0) {
            fire(run, player, action);
            return;
        }

        presenter.show(player, secondsRemaining, run.progress);
        run.task = plugin.getServer().getScheduler().runTaskLater(
                plugin, () -> countdown(run, player, secondsRemaining - 1, action), TICKS_PER_SECOND);
    }

    private void fire(Run run, Player player, Runnable action) {
        if (run.cancelled) {
            return;
        }
        runs.remove(player.getUniqueId(), run);
        action.run();
    }

    private static final class Run {

        final boolean immediate;
        final VisitProgress progress;
        volatile boolean cancelled;
        BukkitTask task;

        Run(boolean immediate, VisitProgress progress) {
            this.immediate = immediate;
            this.progress = progress;
        }

        void cancel() {
            cancelled = true;
            if (task != null) {
                task.cancel();
            }
        }
    }
}
