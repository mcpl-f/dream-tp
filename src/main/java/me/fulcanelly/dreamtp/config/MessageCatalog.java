package me.fulcanelly.dreamtp.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.Map;

/**
 * Player-facing text from lang/&lt;locale&gt;.yml, one entry per locale (e.g. "en", "ru") -
 * mirrors tg-bridge-boundary-guard's split of settings (config.yml) from messages.
 */
public final class MessageCatalog {

    private final String defaultLocale;
    private final Map<String, ConfigurationSection> locales;

    public MessageCatalog(String defaultLocale, Map<String, ? extends ConfigurationSection> locales) {
        this.defaultLocale = defaultLocale;
        this.locales = Map.copyOf(locales);
    }

    public String defaultLocale() {
        return defaultLocale;
    }

    public String message(String locale, String key) {
        String localized = messageIn(locale, key);
        if (localized != null) {
            return localized;
        }

        String fallback = messageIn(defaultLocale, key);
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
        return messageListIn(defaultLocale, key, messageListIn("en", key, List.of()));
    }

    private List<String> messageListIn(String locale, String key, List<String> fallback) {
        ConfigurationSection section = locales.get(locale);
        return section != null && section.isSet(key) ? section.getStringList(key) : fallback;
    }

    private String messageIn(String locale, String key) {
        ConfigurationSection section = locales.get(locale);
        return section == null ? null : section.getString(key);
    }
}
