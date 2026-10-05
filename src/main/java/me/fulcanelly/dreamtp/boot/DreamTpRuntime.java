package me.fulcanelly.dreamtp.boot;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.persistence.LocalDatabase;

import org.bukkit.entity.Player;

import java.sql.SQLException;

/**
 * Owns what needs cleanup on shutdown. Per-player transient work is cancelled through the components
 * that own it (coordinator: pending hops, schedule: timers/countdowns); the database is closed last,
 * even if cancelling something fails.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class DreamTpRuntime {

    private final DreamCoordinator coordinator;
    private final DreamSchedule schedule;
    private final LocalDatabase database;

    /** Whether the player has a live dream session in memory; never touches the database. */
    public boolean isDreaming(Player player) {
        return coordinator.isActive(player);
    }

    public void stop() throws SQLException {
        try {
            schedule.cancelAll();
            coordinator.shutdown();
        } finally {
            database.close();
        }
    }
}
