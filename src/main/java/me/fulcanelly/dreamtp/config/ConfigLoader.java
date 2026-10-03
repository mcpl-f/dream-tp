package me.fulcanelly.dreamtp.config;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.BedBouncesSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EffectsSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.FinishSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.InteractionSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.PointSelectionSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.TeleportSettings;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The only place that reads raw YAML: config.yml becomes a validated {@link DreamTpConfig},
 * lang/*.yml becomes a {@link MessageCatalog}. Missing keys fall back to the defaults below.
 */
@RequiredArgsConstructor
public final class ConfigLoader {

    private static final List<String> SHIPPED_LOCALES = List.of("en", "ru");
    private static final Pattern DURATION = Pattern.compile("(\\d{1,9})\\s*([smhSMH])");

    private final JavaPlugin plugin;

    /** @throws InvalidConfigException listing every invalid value */
    public DreamTpConfig load() {
        return parse(plugin.getConfig());
    }

    /** @throws InvalidConfigException listing every invalid value */
    public static DreamTpConfig parse(ConfigurationSection root) {
        List<String> problems = new ArrayList<>();
        Reader in = new Reader(root, problems);
        Reader.FinishModes finishModes = in.finishModes("finish.mode");

        DreamTpConfig config = new DreamTpConfig(
                in.string("default-locale", "en"),
                new EligibilitySettings(
                        in.modes("eligibility.mode", EligibilitySettings.Mode.class,
                                EnumSet.of(EligibilitySettings.Mode.PLAYTIME)),
                        in.decimal("eligibility.max-playtime-hours", 2.0)),
                new BedBouncesSettings(
                        in.bool("bed-bounces.enabled", true),
                        in.integer("bed-bounces.count", 3),
                        in.integer("bed-bounces.max-gap-millis", 1200)),
                new PointSelectionSettings(
                        in.mode("point-selection.mode", PointSelectionSettings.Mode.class,
                                PointSelectionSettings.Mode.FINITE),
                        in.bool("point-selection.random-order", true),
                        in.integer("point-selection.ensure-last-points-uniq", 1)),
                new FinishSettings(
                        finishModes.modes(),
                        in.decimal("finish.max-playtime-hours", 2.0),
                        finishModes.maxVisits(),
                        in.mode("finish.exit-mode", FinishSettings.ExitMode.class,
                                FinishSettings.ExitMode.RETURN_ORIGIN)),
                new NewcomerSettings(in.waves("newcomer.waves")),
                new TeleportSettings(
                        in.mode("teleport.mode", TeleportSettings.Mode.class, TeleportSettings.Mode.HOP),
                        new HopSettings(
                                in.integer("teleport.hop.count", 3),
                                in.decimal("teleport.hop.radius", 14.0),
                                in.integer("teleport.hop.delay-millis", 350)),
                        new EffectsSettings(
                                in.constants("teleport.effects.particle", Particle.class, List.of(Particle.PORTAL)),
                                in.constants("teleport.effects.sound", Sound.class,
                                        List.of(Sound.ENTITY_ENDERMAN_TELEPORT)))),
                new ScheduleSettings(
                        in.integer("schedule.first-enter-delay-seconds", 3),
                        in.integer("schedule.next-point-interval-seconds", 30),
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
                        in.bool("interaction.adventure-arm-swing-fallback", false)),
                new SharedDreamsSettings(
                        in.bool("shared-dreams.enabled", false),
                        in.mode("shared-dreams.tp-mode", SharedDreamsSettings.TpMode.class,
                                SharedDreamsSettings.TpMode.TO_PLAYER),
                        in.mode("shared-dreams.join-target", SharedDreamsSettings.JoinTarget.class,
                                SharedDreamsSettings.JoinTarget.RANDOM),
                        in.mode("shared-dreams.on-trigger-tp", SharedDreamsSettings.TransitionShare.class,
                                SharedDreamsSettings.TransitionShare.ALL),
                        in.mode("shared-dreams.on-timer-tp", SharedDreamsSettings.TransitionShare.class,
                                SharedDreamsSettings.TransitionShare.INDEPENDENT),
                        in.mode("shared-dreams.all-point-selection", SharedDreamsSettings.AllPointSelection.class,
                                SharedDreamsSettings.AllPointSelection.TRIGGERER),
                        in.integer("shared-dreams.recent-point-window", 3)));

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
                YamlConfiguration lang = YamlConfiguration.loadConfiguration(file);
                fillMissingFromBundled(locale, lang);
                locales.put(locale, lang);
            }
        }
        return new MessageCatalog(defaultLocale, locales);
    }

    // A lang file saved by an older version lacks the lines added since; those come from the jar's copy (in memory,
    // the file is not touched), so an upgrade does not silence them. Whatever the file sets - even an empty list - stays.
    private void fillMissingFromBundled(String locale, YamlConfiguration lang) {
        InputStream resource = plugin.getResource("lang/" + locale + ".yml");
        if (resource == null) {
            return;
        }
        try (java.io.Reader reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            YamlConfiguration bundled = YamlConfiguration.loadConfiguration(reader);
            for (String key : bundled.getKeys(false)) {
                if (!lang.isSet(key)) {
                    lang.set(key, bundled.get(key));
                }
            }
        } catch (IOException e) {
            plugin.getLogger().warning("DreamTP could not read the bundled lang/" + locale + ".yml: " + e.getMessage());
        }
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
            return modeOf(path, type, root.get(path), fallback);
        }

        /** A list of kebab-case values (a single plain value counts as a list of one). */
        <E extends Enum<E>> Set<E> modes(String path, Class<E> type, Set<E> fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            Object raw = root.get(path);
            List<?> items = raw instanceof List<?> list ? list : List.of(raw);
            if (items.isEmpty()) {
                problems.add(path + ": must list at least one mode (expected one of: " + expected(type) + ")");
                return fallback;
            }

            Set<E> modes = EnumSet.noneOf(type);
            for (Object item : items) {
                E mode = modeOf(path, type, item, null);
                if (mode != null) {
                    modes.add(mode);
                }
            }
            return modes.isEmpty() ? fallback : modes;
        }

        /** What {@code finish.mode} lists, and the number of its {@code max-visits: N} item (0 if there is none). */
        record FinishModes(Set<FinishSettings.Mode> modes, int maxVisits) {}

        /**
         * {@code finish.mode}: a list of kebab-case modes, one of which can be written as {@code max-visits: 5} because it
         * carries a number (a plain value counts as a list of one).
         */
        FinishModes finishModes(String path) {
            FinishModes fallback = new FinishModes(EnumSet.of(FinishSettings.Mode.POINTS_EXHAUSTED), 0);
            if (!root.isSet(path)) {
                return fallback;
            }
            Object raw = root.get(path);
            List<?> items = raw instanceof List<?> list ? list : List.of(raw);
            if (items.isEmpty()) {
                problems.add(path + ": must list at least one mode (expected one of: "
                        + expected(FinishSettings.Mode.class) + ")");
                return fallback;
            }

            Set<FinishSettings.Mode> modes = EnumSet.noneOf(FinishSettings.Mode.class);
            int maxVisits = 0;
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                String itemPath = path + "[" + i + "]";
                if (item instanceof Map<?, ?> entry) {
                    if (entry.size() == 1 && "max-visits".equals(String.valueOf(entry.keySet().iterator().next()))) {
                        modes.add(FinishSettings.Mode.MAX_VISITS);
                        Object value = entry.values().iterator().next();
                        maxVisits = value instanceof Integer count ? count : problem(itemPath + ".max-visits", "a whole number", value, 0);
                    } else {
                        problems.add(itemPath + ": must be a mode or 'max-visits: <number>' (got '" + item + "')");
                    }
                    continue;
                }
                FinishSettings.Mode mode = modeOf(path, FinishSettings.Mode.class, item, null);
                if (mode == FinishSettings.Mode.MAX_VISITS) {
                    problems.add(itemPath + ": max-visits needs a number, write it as '- max-visits: 5'");
                } else if (mode != null) {
                    modes.add(mode);
                }
            }
            return modes.isEmpty() ? fallback : new FinishModes(modes, maxVisits);
        }

        private <E extends Enum<E>> E modeOf(String path, Class<E> type, Object value, E fallback) {
            String raw = String.valueOf(value);
            for (E constant : type.getEnumConstants()) {
                if (kebab(constant).equals(raw.trim().toLowerCase(Locale.ROOT))) {
                    return constant;
                }
            }
            problems.add(path + ": unknown value '" + raw + "' (expected one of: " + expected(type) + ")");
            return fallback;
        }

        private <E extends Enum<E>> String expected(Class<E> type) {
            return Arrays.stream(type.getEnumConstants()).map(ConfigLoader::kebab).collect(Collectors.joining(", "));
        }

        /** {@code newcomer.waves}: a list of {@code {at-playtime: 3m, visits: 3}}; a wave is identified by its position. */
        List<NewcomerSettings.Wave> waves(String path) {
            if (!root.isSet(path)) {
                return List.of();
            }
            if (!(root.get(path) instanceof List<?> entries)) {
                problems.add(path + ": must be a list of waves (got '" + root.get(path) + "')");
                return List.of();
            }

            List<NewcomerSettings.Wave> waves = new ArrayList<>();
            for (int i = 0; i < entries.size(); i++) {
                String wavePath = path + "[" + i + "]";
                if (!(entries.get(i) instanceof Map<?, ?> entry)) {
                    problems.add(wavePath + ": must have at-playtime and visits");
                    waves.add(new NewcomerSettings.Wave(0, 1));     // keeps later paths aligned
                    continue;
                }
                waves.add(new NewcomerSettings.Wave(
                        durationSeconds(entry.get("at-playtime"), wavePath + ".at-playtime"),
                        wholeNumber(entry.get("visits"), wavePath + ".visits")));
            }
            return waves;
        }

        /** {@code 30s}, {@code 3m} or {@code 1h}. */
        private long durationSeconds(Object raw, String path) {
            if (raw == null) {
                problems.add(path + ": is required");
                return 0L;
            }
            Matcher duration = DURATION.matcher(String.valueOf(raw).trim());
            if (!duration.matches()) {
                return problem(path, "a duration like 30s, 3m or 1h", raw, 0L);
            }
            long amount = Long.parseLong(duration.group(1));
            return switch (duration.group(2).toLowerCase(Locale.ROOT)) {
                case "h" -> amount * 3600;
                case "m" -> amount * 60;
                default -> amount;
            };
        }

        private int wholeNumber(Object raw, String path) {
            if (raw == null) {
                problems.add(path + ": is required");
                return 1;
            }
            return raw instanceof Integer value ? value : problem(path, "a whole number", raw, 1);
        }

        /** Bukkit named constants (e.g. Particles or Sounds) by their upper-case field names; a plain value counts as a list of one. */
        <T> List<T> constants(String path, Class<T> type, List<T> fallback) {
            if (!root.isSet(path)) {
                return fallback;
            }
            Object raw = root.get(path);
            List<?> items = raw instanceof List<?> list ? list : List.of(raw);
            if (items.isEmpty()) {
                problems.add(path + ": must list at least one " + type.getSimpleName().toLowerCase(Locale.ROOT));
                return fallback;
            }

            List<T> constants = new ArrayList<>();
            for (Object item : items) {
                T constant = constantOf(path, type, item);
                if (constant != null) {
                    constants.add(constant);
                }
            }
            return constants.isEmpty() ? fallback : constants;
        }

        private <T> T constantOf(String path, Class<T> type, Object item) {
            String raw = String.valueOf(item);
            try {
                return type.cast(type.getField(raw.trim().toUpperCase(Locale.ROOT)).get(null));
            } catch (ReflectiveOperationException | ClassCastException e) {
                problems.add(path + ": unknown " + type.getSimpleName().toLowerCase(Locale.ROOT) + " '" + raw + "'");
                return null;
            }
        }

        private <T> T typeProblem(String path, String expected, T fallback) {
            return problem(path, expected, root.get(path), fallback);
        }

        private <T> T problem(String path, String expected, Object got, T fallback) {
            problems.add(path + ": must be " + expected + " (got '" + got + "')");
            return fallback;
        }
    }

    private static String kebab(Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
