package me.fulcanelly.dreamtp.jobs;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.services.eligibility.PlayerEligibilityService;
import me.fulcanelly.dreamtp.services.teleport.DreamSessionService;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;

/**
 * Every {@code teleport.interval-seconds}, hops each active dreamer to their next showcase
 * point, and ends the dream for anyone who aged out of eligibility mid-session.
 *
 * TODO(open question, see open-questions.md#late-joiners): players who never got a session
 * started (e.g. the plugin was reloaded while they were already online) are skipped here -
 * only NewPlayerJoinListener starts one. Worth deciding whether this job should also
 * bootstrap eligible online players it finds without an active session.
 */
@RequiredArgsConstructor
public final class PeriodicDreamTeleportJob implements Runnable {

    private final Plugin plugin;
    private final DreamSessionService dreamSessions;
    private final PlayerEligibilityService eligibility;

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                if (!dreamSessions.isActive(player)) {
                    continue;
                }
                if (eligibility.isEligible(player)) {
                    dreamSessions.beginOrContinue(player);
                } else {
                    dreamSessions.endSession(player);
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("DreamTP periodic job failed for " + player.getName() + ": " + e.getMessage());
            }
        }
    }
}
