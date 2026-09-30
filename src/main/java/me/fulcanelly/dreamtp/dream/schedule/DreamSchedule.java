package me.fulcanelly.dreamtp.dream.schedule;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;

/**
 * Every {@code teleport.interval-seconds}, asks the coordinator to move each active dreamer to
 * their next showcase point; the coordinator decides whether that ends the dream instead.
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

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                if (dreamSessions.isActive(player)) {
                    dreamSessions.beginOrContinue(player);
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("DreamTP periodic job failed for " + player.getName() + ": " + e.getMessage());
            }
        }
    }
}
