package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** On quit, drops the player's live dream work (timers, countdowns, pending hops); progress stays saved. */
@RequiredArgsConstructor
public final class PlayerQuitListener implements Listener {

    private final DreamCoordinator coordinator;

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        coordinator.onQuit(event.getPlayer());
    }
}
