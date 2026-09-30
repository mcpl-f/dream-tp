package me.fulcanelly.dreamtp.dream.schedule;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.eligibility.PlayerEligibilityStrategy;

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
 * only PlayerJoinListener starts one. Worth deciding whether this job should also
 * bootstrap eligible online players it finds without an active session.
 */
@RequiredArgsConstructor
public final class DreamSchedule implements Runnable {

    private final Plugin plugin;
    private final DreamCoordinator dreamSessions;
    private final PlayerEligibilityStrategy eligibility;

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                if (!dreamSessions.isActive(player)) {
                    continue;
                }
                // TODO(#1): ending a dream is not an eligibility concern; replace this with the
                // independent end condition / selection-exhausted signal once those exist.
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
