package me.fulcanelly.dreamtp.dream.listeners;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.eligibility.PlayerEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;

class PlayerJoinQuitListenerTest {

    private final Player player = mock(Player.class);
    private final PlayerEligibilityStrategy eligibility = mock(PlayerEligibilityStrategy.class);
    private final DreamCoordinator coordinator = mock(DreamCoordinator.class);
    private final DreamSchedule schedule = mock(DreamSchedule.class);
    private PlayerJoinListener joinListener;

    @BeforeEach
    void setUp() {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("listener-test"));
        when(player.getName()).thenReturn("newbie");
        joinListener = new PlayerJoinListener(plugin, eligibility, coordinator, schedule);
    }

    private void join() {
        joinListener.onJoin(new PlayerJoinEvent(player, "joined"));
    }

    @Test
    void eligiblePlayerGetsTheInitialCountdown() {
        when(eligibility.isEligible(player)).thenReturn(true);

        join();

        verify(schedule).initialCountdown(any(), any());
    }

    @Test
    void ineligiblePlayerWithoutASavedDreamIsLeftAlone() throws SQLException {
        when(eligibility.isEligible(player)).thenReturn(false);
        when(coordinator.hasSavedDream(player)).thenReturn(false);

        join();

        verify(schedule, never()).initialCountdown(any(), any());
    }

    @Test
    void playerWhoQuitMidDreamResumesEvenIfNoLongerEligible() throws SQLException {
        when(eligibility.isEligible(player)).thenReturn(false);
        when(coordinator.hasSavedDream(player)).thenReturn(true);

        join();

        verify(schedule).initialCountdown(any(), any());
    }

    @Test
    void aFailedSavedDreamLookupFallsBackToEligibility() throws SQLException {
        when(eligibility.isEligible(player)).thenReturn(false);
        when(coordinator.hasSavedDream(player)).thenThrow(new SQLException("db down"));

        join();

        verify(schedule, never()).initialCountdown(any(), any());
    }

    @Test
    void quitHandsThePlayerToTheCoordinator() {
        new PlayerQuitListener(coordinator).onQuit(new PlayerQuitEvent(player, "left"));

        verify(coordinator).onQuit(player);
    }
}
