package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.eligibility.PlayerEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.presentation.CountdownPresenter;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;

/** On join, counts down ({@code teleport.first-delay-seconds}) then starts the dream. */
@RequiredArgsConstructor
public final class PlayerJoinListener implements Listener {

    private final Plugin plugin;
    private final ScheduleSettings schedule;
    private final PlayerEligibilityStrategy eligibility;
    private final DreamCoordinator dreamSessions;
    private final CountdownPresenter countdown;

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!eligibility.isEligible(player)) {
            return;
        }
        countdown.start(player, schedule.firstDelaySeconds(), () -> startDream(player));
    }

    private void startDream(Player player) {
        try {
            dreamSessions.beginOrContinue(player);
        } catch (SQLException e) {
            plugin.getLogger().warning("DreamTP failed to start a session for " + player.getName() + ": " + e.getMessage());
        }
    }
}
