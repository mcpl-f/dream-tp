package me.fulcanelly.dreamtp.boot;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.SQLException;

import org.bukkit.entity.Player;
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

    /*
     * other plugin asks isDreaming(player)
     *    -> answered from the live sessions the coordinator holds in memory
     *    -> true while the player has an active session, false otherwise
     *    -> the database is never queried
     */
    @Test
    void aPlayerWithALiveSessionIsDreaming() {
        Player player = mock(Player.class);
        when(coordinator.isActive(player)).thenReturn(true);

        assertTrue(runtime.isDreaming(player));
    }

    @Test
    void aPlayerWithoutALiveSessionIsNotDreaming() {
        Player player = mock(Player.class);
        when(coordinator.isActive(player)).thenReturn(false);

        assertFalse(runtime.isDreaming(player));
    }

    @Test
    void askingWhetherAPlayerIsDreamingNeverTouchesTheDatabase() {
        runtime.isDreaming(mock(Player.class));

        verifyNoInteractions(database);
    }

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
