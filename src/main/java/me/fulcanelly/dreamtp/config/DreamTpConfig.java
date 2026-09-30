package me.fulcanelly.dreamtp.config;

import java.util.List;
import java.util.Map;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/** The single adapter from Bukkit YAML configuration to plugin settings. */
public final class DreamTpConfig {

    private static final long TICKS_PER_SECOND = 20L;

    private final FileConfiguration source;

    // One entry per locale (e.g. "en", "ru"), loaded from lang/<locale>.yml -
    // mirrors tg-bridge-boundary-guard's split of settings (config.yml) from
    // player-facing text (lang/*.yml).
    private final Map<String, ConfigurationSection> locales;

    public DreamTpConfig(FileConfiguration source, Map<String, ? extends ConfigurationSection> locales) {
        this.source = source;
        this.locales = Map.copyOf(locales);
    }

    public boolean enabled() {
        return source.getBoolean("enabled", true);
    }

    public String defaultLocale() {
        return source.getString("default-locale", "en");
    }

    public double maxPlaytimeHours() {
        return source.getDouble("eligibility.max-playtime-hours", 2.0);
    }

    public long firstDelayTicks() {
        return source.getLong("teleport.first-delay-seconds", 3L) * TICKS_PER_SECOND;
    }

    public long intervalTicks() {
        return source.getLong("teleport.interval-seconds", 30L) * TICKS_PER_SECOND;
    }

    public int hops() {
        return Math.max(1, source.getInt("teleport.hops", 3));
    }

    public long hopDelayMillis() {
        return Math.max(0L, source.getLong("teleport.hop-delay-millis", 350L));
    }

    public double hopRadiusBlocks() {
        return Math.max(0.0, source.getDouble("teleport.hop-radius-blocks", 14.0));
    }

    /** Bukkit event names (see {@code dream.listeners.DreamInteractionListener}) to intercept mid-dream. */
    public List<String> interactionTriggers() {
        return source.getStringList("interaction.trigger-on");
    }

    public String hopParticle() {
        return source.getString("effects.hop-particle", "PORTAL");
    }

    public String hopSound() {
        return source.getString("effects.hop-sound", "ENTITY_ENDERMAN_TELEPORT");
    }

    /** Chance [0, 1] to send a player back to their real position instead of another showcase point. */
    public double returnChance() {
        return clamp01(source.getDouble("return.chance", 0.7));
    }

    public String message(String locale, String key) {
        String localized = messageIn(locale, key);
        if (localized != null) {
            return localized;
        }

        String fallback = messageIn(defaultLocale(), key);
        if (fallback != null) {
            return fallback;
        }

        String english = messageIn("en", key);
        return english != null ? english : key;
    }

    public List<String> messageList(String locale, String key) {
        ConfigurationSection section = locales.get(locale);
        if (section != null && section.isSet(key)) {
            return section.getStringList(key);
        }
        return messageListIn(defaultLocale(), key, messageListIn("en", key, List.of()));
    }

    private List<String> messageListIn(String locale, String key, List<String> fallback) {
        ConfigurationSection section = locales.get(locale);
        return section != null && section.isSet(key) ? section.getStringList(key) : fallback;
    }

    private String messageIn(String locale, String key) {
        ConfigurationSection section = locales.get(locale);
        return section == null ? null : section.getString(key);
    }

    private double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
