package me.fulcanelly.dreamtp.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig;
import me.fulcanelly.dreamtp.services.eligibility.PlayerEligibilityService;
import me.fulcanelly.dreamtp.services.messages.DreamMessageService;
import me.fulcanelly.dreamtp.services.teleport.DreamSessionService;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;

/** On join, counts down ({@code teleport.first-delay-seconds}) then starts the dream. */
@RequiredArgsConstructor
public final class NewPlayerJoinListener implements Listener {

    private static final long TICKS_PER_SECOND = 20L;

    private final Plugin plugin;
    private final DreamTpConfig config;
    private final PlayerEligibilityService eligibility;
    private final DreamSessionService dreamSessions;
    private final DreamMessageService messages;

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!config.enabled() || !eligibility.isEligible(player)) {
            return;
        }
        scheduleCountdown(player, config.firstDelayTicks() / TICKS_PER_SECOND);
    }

    private void scheduleCountdown(Player player, long secondsRemaining) {
        if (!player.isOnline()) {
            return;
        }
        if (secondsRemaining <= 0) {
            startDream(player);
            return;
        }

        player.sendMessage(messages.countdown(player, secondsRemaining));
        plugin.getServer().getScheduler().runTaskLater(
                plugin, () -> scheduleCountdown(player, secondsRemaining - 1), TICKS_PER_SECOND);
    }

    private void startDream(Player player) {
        try {
            dreamSessions.beginOrContinue(player);
        } catch (SQLException e) {
            plugin.getLogger().warning("DreamTP failed to start a session for " + player.getName() + ": " + e.getMessage());
        }
    }
}
