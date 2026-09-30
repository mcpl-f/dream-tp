package me.fulcanelly.dreamtp;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.bukkit.scheduler.BukkitTask;

/** Owns the periodic task started during startup, cancelled on shutdown. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class DreamTpRuntime {

    private final BukkitTask periodicTeleportTask;

    public void stop() {
        periodicTeleportTask.cancel();
    }
}
