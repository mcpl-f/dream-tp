package me.fulcanelly.dreamtp.config;

import lombok.RequiredArgsConstructor;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads config.yml and lang/*.yml from the plugin's data folder into a {@link DreamTpConfig}. */
@RequiredArgsConstructor
public final class ConfigLoader {

    private static final List<String> SHIPPED_LOCALES = List.of("en", "ru");

    private final JavaPlugin plugin;

    public DreamTpConfig load() {
        return new DreamTpConfig(plugin.getConfig(), loadLocales());
    }

    // Mirrors BoundaryGuardBootstrap#loadLocales: shipped lang/*.yml are saved to the data
    // folder on first run, then every lang/*.yml actually present is loaded, so an admin
    // can add or edit a translation without a code change.
    private Map<String, ConfigurationSection> loadLocales() {
        for (String locale : SHIPPED_LOCALES) {
            plugin.saveResource("lang/" + locale + ".yml", false);
        }

        File langDir = new File(plugin.getDataFolder(), "lang");
        File[] files = langDir.listFiles((dir, name) -> name.endsWith(".yml"));

        Map<String, ConfigurationSection> locales = new LinkedHashMap<>();
        if (files != null) {
            for (File file : files) {
                String locale = file.getName().substring(0, file.getName().length() - ".yml".length());
                locales.put(locale, YamlConfiguration.loadConfiguration(file));
            }
        }
        return locales;
    }
}
