package me.fulcanelly.dreamtp.boot;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.persistence.LocalDatabase;

class DreamTpRuntimeTest {

    private final DreamCoordinator coordinator = mock(DreamCoordinator.class);
    private final DreamSchedule schedule = mock(DreamSchedule.class);
    private final LocalDatabase database = mock(LocalDatabase.class);
    private final DreamTpRuntime runtime = new DreamTpRuntime(coordinator, schedule, database);

    @Test
    void disableCancelsPendingWorkThenClosesTheDatabase() throws SQLException {
        runtime.stop();

        InOrder order = inOrder(schedule, coordinator, database);
        order.verify(schedule).cancelAll();
        order.verify(coordinator).shutdown();
        order.verify(database).close();
    }

    @Test
    void theDatabaseIsStillClosedWhenCancellingWorkFails() throws SQLException {
        doThrow(new IllegalStateException("boom")).when(schedule).cancelAll();

        assertThrows(IllegalStateException.class, runtime::stop);

        verify(database).close();
    }
}
