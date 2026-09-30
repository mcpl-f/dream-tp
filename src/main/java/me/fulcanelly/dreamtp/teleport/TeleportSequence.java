package me.fulcanelly.dreamtp.teleport;

import org.bukkit.scheduler.BukkitTask;

/**
 * Handle to one player's in-flight teleport. The owner of the player's Dream state keeps at most
 * one and calls {@link #cancel()} before starting another; a cancelled sequence never teleports,
 * plays effects or reports an outcome again.
 */
public final class TeleportSequence {

    private boolean cancelled;
    private boolean finished;
    private BukkitTask pending;

    public void cancel() {
        cancelled = true;
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
    }

    /** True until the sequence finished (arrived or failed) or was cancelled. */
    public boolean isActive() {
        return !cancelled && !finished;
    }

    boolean isCancelled() {
        return cancelled;
    }

    void finish() {
        finished = true;
        pending = null;
    }

    void setPending(BukkitTask task) {
        pending = task;
    }
}
