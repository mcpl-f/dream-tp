package me.fulcanelly.dreamtp.config;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EffectsSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EndSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ExitSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.InteractionSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.PointSelectionSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.TeleportSettings;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The only place that reads raw YAML: config.yml becomes a validated {@link DreamTpConfig},
 * lang/*.yml becomes a {@link MessageCatalog}. Missing keys fall back to the defaults below.
 */
@RequiredArgsConstructor
public final class ConfigLoader {

    private static final List<String> SHIPPED_LOCALES = List.of("en", "ru");

    private final JavaPlugin plugin;

    /** @throws InvalidConfigException listing every invalid value */
    public DreamTpConfig load() {
        return parse(plugin.getConfig());
    }

    /** @throws InvalidConfigException listing every invalid value */
    public static DreamTpConfig parse(ConfigurationSection root) {
        List<String> problems = new ArrayList<>();
        Reader in = new Reader(root, problems);

        DreamTpConfig config = new DreamTpConfig(
                in.string("default-locale", "en"),
                new EligibilitySettings(
                        in.mode("eligibility.mode", EligibilitySettings.Mode.class, EligibilitySettings.Mode.PLAYTIME),
                        in.decimal("eligibility.max-playtime-hours", 2.0)),
                new PointSelectionSettings(
                        in.mode("point-selection.mode", PointSelectionSettings.Mode.class,
                                PointSelectionSettings.Mode.FINITE)),
                new EndSettings(
                        in.mode("end.mode", EndSettings.Mode.class, EndSettings.Mode.POINTS_EXHAUSTED),
                        in.decimal("end.max-playtime-hours", 2.0)),
                new ExitSettings(
                        in.mode("exit.mode", ExitSettings.Mode.class, ExitSettings.Mode.RETURN_ORIGIN)),
                new TeleportSettings(
                        in.mode("teleport.mode", TeleportSettings.Mode.class, TeleportSettings.Mode.HOP),
                        new HopSettings(
                                in.integer("teleport.hop.count", 3),
                                in.decimal("teleport.hop.radius", 14.0),
                                in.integer("teleport.hop.delay-millis", 350)),
                        new EffectsSettings(
                                in.constant("teleport.effects.particle", Particle.class, Particle.PORTAL),
                                in.constant("teleport.effects.sound", Sound.class, Sound.ENTITY_ENDERMAN_TELEPORT))),
                new ScheduleSettings(
                        in.integer("schedule.first-delay-seconds", 3),
                        in.integer("schedule.interval-seconds", 30),
                        in.integer("schedule.countdown-seconds", 3),
                        in.mode("schedule.countdown-display", ScheduleSettings.CountdownDisplay.class,
                                ScheduleSettings.CountdownDisplay.TITLE)),
                new InteractionSettings(
                        in.bool("interaction.block-break", true),
                        in.bool("interaction.block-place", true),
                        in.bool("interaction.container-open", true),
                        in.bool("interaction.block-interact", true),
                        new InteractionSettings.Allow(
                                in.bool("interaction.allow.doors", true),
                                in.bool("interaction.allow.buttons", true),
                                in.bool("interaction.allow.levers", true)),
                        in.bool("interaction.adventure-arm-swing-fallback", false)));

        problems.addAll(new ConfigValidator().validate(config));
        if (!problems.isEmpty()) {
            throw new InvalidConfigException(problems);
        }
        return config;
    }

    // Mirrors BoundaryGuardBootstrap#loadLocales: shipped lang/*.yml are saved to the data
    // folder on first run, then every lang/*.yml actually present is loaded, so an admin
    // can add or edit a translation without a code change.
    public MessageCatalog loadMessages(String defaultLocale) {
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
        return new MessageCatalog(defaultLocale, locales);
    }

    /** Typed reads that record a type/unknown-value problem (and use the default) instead of guessing. */
    @RequiredArgsConstructor
    private static final class Reader {

        private final ConfigurationSection root;
        private final List<String> problems;

        String string(String path, String fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            if (!root.isString(path)) {
                return typeProblem(path, "text", fallback);
            }
            return root.getString(path);
        }

        boolean bool(String path, boolean fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            return root.isBoolean(path) ? root.getBoolean(path) : typeProblem(path, "true or false", fallback);
        }

        int integer(String path, int fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            return root.isInt(path) ? root.getInt(path) : typeProblem(path, "a whole number", fallback);
        }

        double decimal(String path, double fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            return root.isInt(path) || root.isDouble(path)
                    ? root.getDouble(path)
                    : typeProblem(path, "a number", fallback);
        }

        /** Kebab-case YAML value (e.g. {@code points-exhausted}) to enum constant. */
        <E extends Enum<E>> E mode(String path, Class<E> type, E fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            String raw = String.valueOf(root.get(path));
            for (E constant : type.getEnumConstants()) {
                if (kebab(constant).equals(raw.trim().toLowerCase(Locale.ROOT))) {
                    return constant;
                }
            }
            String expected = Arrays.stream(type.getEnumConstants())
                    .map(ConfigLoader::kebab)
                    .collect(Collectors.joining(", "));
            problems.add(path + ": unknown value '" + raw + "' (expected one of: " + expected + ")");
            return fallback;
        }

        /** Bukkit named constant (e.g. Particle or Sound) by its upper-case field name. */
        <T> T constant(String path, Class<T> type, T fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            String raw = String.valueOf(root.get(path));
            try {
                Object value = type.getField(raw.trim().toUpperCase(Locale.ROOT)).get(null);
                return type.cast(value);
            } catch (ReflectiveOperationException | ClassCastException e) {
                problems.add(path + ": unknown " + type.getSimpleName().toLowerCase(Locale.ROOT)
                        + " '" + raw + "'");
                return fallback;
            }
        }

        private <T> T typeProblem(String path, String expected, T fallback) {
            problems.add(path + ": must be " + expected + " (got '" + root.get(path) + "')");
            return fallback;
        }
    }

    private static String kebab(Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
