package me.fulcanelly.dreamtp.dream.listeners;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.DreamCoordinator;

/** What a joining player gets is the coordinator's call (see DreamCoordinatorTest); listeners only hand over. */
class PlayerJoinQuitListenerTest {

    private final Player player = mock(Player.class);
    private final DreamCoordinator coordinator = mock(DreamCoordinator.class);

    @Test
    void joinHandsThePlayerToTheCoordinator() {
        new PlayerJoinListener(coordinator).onJoin(new PlayerJoinEvent(player, "joined"));

        verify(coordinator).onJoin(player);
    }

    @Test
    void quitHandsThePlayerToTheCoordinator() {
        new PlayerQuitListener(coordinator).onQuit(new PlayerQuitEvent(player, "left"));

        verify(coordinator).onQuit(player);
    }
}
