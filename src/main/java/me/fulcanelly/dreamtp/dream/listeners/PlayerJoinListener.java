package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.eligibility.PlayerEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;

/** On join, counts down ({@code schedule.first-delay-seconds}) then starts or resumes the dream. */
@RequiredArgsConstructor
public final class PlayerJoinListener implements Listener {

    private final Plugin plugin;
    private final PlayerEligibilityStrategy eligibility;
    private final DreamCoordinator dreamSessions;
    private final DreamSchedule schedule;

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!eligibility.isEligible(player) && !hasSavedDream(player)) {
            return;
        }
        schedule.initialCountdown(player, () -> startDream(player));
    }

    // A player who quit mid-dream resumes it even if they would no longer qualify (e.g. first-join mode).
    private boolean hasSavedDream(Player player) {
        try {
            return dreamSessions.hasSavedDream(player);
        } catch (SQLException e) {
            plugin.getLogger().warning("DreamTP could not check " + player.getName() + "'s saved dream: " + e.getMessage());
            return false;
        }
    }

    private void startDream(Player player) {
        try {
            dreamSessions.beginOrContinue(player);
        } catch (SQLException e) {
            plugin.getLogger().warning("DreamTP failed to start a session for " + player.getName() + ": " + e.getMessage());
        }
    }
}
