package me.fulcanelly.dreamtp.dream.schedule;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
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
 * reset(player, action):      interval-seconds -> countdown-seconds (shown) -> action
 * triggerNow(player, action): (cancels everything) -> next tick -> action
 * </pre>
 *
 * The action decides what happens when the run is due (the coordinator moves the player on).
 */
@RequiredArgsConstructor
public final class DreamSchedule {

    private static final long TICKS_PER_SECOND = 20L;

    private final Plugin plugin;
    private final ScheduleSettings settings;
    private final CountdownPresenter presenter;

    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

    /** Count down {@code first-delay-seconds} (used after join), then run the action. */
    public void initialCountdown(Player player, Runnable action) {
        Run run = register(player, false);
        countdown(run, player, settings.firstDelaySeconds(), action);
    }

    /** Starts a fresh interval (call after every successful arrival): wait, count down, then run the action. */
    public void reset(Player player, Runnable action) {
        Run run = register(player, false);
        run.task = plugin.getServer().getScheduler().runTaskLater(
                plugin,
                () -> countdown(run, player, settings.countdownSeconds(), action),
                settings.intervalSeconds() * TICKS_PER_SECOND);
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

        Run run = register(player, true);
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
    private Run register(Player player, boolean immediate) {
        Run run = new Run(immediate);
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

        presenter.show(player, secondsRemaining);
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
        volatile boolean cancelled;
        BukkitTask task;

        Run(boolean immediate) {
            this.immediate = immediate;
        }

        void cancel() {
            cancelled = true;
            if (task != null) {
                task.cancel();
            }
        }
    }
}
