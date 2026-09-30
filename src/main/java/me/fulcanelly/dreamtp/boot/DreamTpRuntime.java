package me.fulcanelly.dreamtp.boot;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.persistence.LocalDatabase;

import java.sql.SQLException;

/** Owns what needs cleanup on shutdown: pending per-player timers/countdowns and the database connection. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class DreamTpRuntime {

    private final DreamSchedule schedule;
    private final LocalDatabase database;

    public void stop() throws SQLException {
        schedule.cancelAll();
        database.close();
    }
}
