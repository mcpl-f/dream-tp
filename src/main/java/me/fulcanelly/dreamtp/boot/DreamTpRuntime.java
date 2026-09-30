package me.fulcanelly.dreamtp.boot;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.persistence.LocalDatabase;

import org.bukkit.scheduler.BukkitTask;

import java.sql.SQLException;

/** Owns what needs cleanup on shutdown: the periodic task and the database connection. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class DreamTpRuntime {

    private final BukkitTask periodicTeleportTask;
    private final LocalDatabase database;

    public void stop() throws SQLException {
        periodicTeleportTask.cancel();
        database.close();
    }
}
