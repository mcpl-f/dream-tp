package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** Hands a joining player to the coordinator, which decides whether a dream (or the wait for one) begins. */
@RequiredArgsConstructor
public final class PlayerJoinListener implements Listener {

    private final DreamCoordinator dreamSessions;

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        dreamSessions.onJoin(event.getPlayer());
    }
}
