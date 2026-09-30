package me.fulcanelly.dreamtp;

import me.fulcanelly.dreamtp.boot.DreamTpBootstrap;
import me.fulcanelly.dreamtp.boot.DreamTpRuntime;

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
