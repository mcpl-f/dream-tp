package me.fulcanelly.dreamtp;

import me.fulcanelly.dreamtp.boot.DreamTpBootstrap;
import me.fulcanelly.dreamtp.boot.DreamTpRuntime;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class DreamTeleportPlugin extends JavaPlugin {

    private DreamTpRuntime runtime;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            runtime = new DreamTpBootstrap(this).start();
        } catch (Exception e) {
            getLogger().severe("DreamTP failed to start: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    /**
     * Public API for other plugins: {@code true} only while the player has a live dream session in
     * memory. A dream saved for resuming on the next join is not active, and neither is any player
     * while DreamTP is not running (failed to start, or disabled).
     */
    public boolean isDreaming(Player player) {
        return runtime != null && runtime.isDreaming(player);
    }

    @Override
    public void onDisable() {
        if (runtime != null) {
            try {
                runtime.stop();
            } catch (Exception e) {
                getLogger().warning("DreamTP failed to shut down cleanly: " + e.getMessage());
            }
            runtime = null;
        }
    }
}
