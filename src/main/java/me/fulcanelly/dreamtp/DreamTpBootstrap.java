package me.fulcanelly.dreamtp;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig;
import me.fulcanelly.dreamtp.database.LocalDatabase;
import me.fulcanelly.dreamtp.database.MigrationRunner;
import me.fulcanelly.dreamtp.database.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.database.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.database.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.jobs.PeriodicDreamTeleportJob;
import me.fulcanelly.dreamtp.listeners.DreamInteractionGuardListener;
import me.fulcanelly.dreamtp.listeners.NewPlayerJoinListener;
import me.fulcanelly.dreamtp.listeners.commands.DreamPointCommand;
import me.fulcanelly.dreamtp.services.eligibility.PlayerEligibilityService;
import me.fulcanelly.dreamtp.services.messages.DreamMessageService;
import me.fulcanelly.dreamtp.services.selection.ShowcasePointSelector;
import me.fulcanelly.dreamtp.services.teleport.DreamHopSequencer;
import me.fulcanelly.dreamtp.services.teleport.DreamSessionService;
import me.fulcanelly.dreamtp.services.teleport.SafeLocationFinder;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Composes DreamTP's services and performs startup registrations.
 *
 * Kept as one flat sequence of construction + registration steps rather than a shared
 * context/service-locator - see trust-me-bro/plan.md's "Structure Note" for why that's the
 * right call for a plugin this size.
 */
@RequiredArgsConstructor
public final class DreamTpBootstrap {

    private static final List<String> SHIPPED_LOCALES = List.of("en", "ru");

    private final DreamTeleportPlugin plugin;

    public DreamTpRuntime start() throws SQLException {
        DreamTpConfig config = new DreamTpConfig(plugin.getConfig(), loadLocales());

        LocalDatabase database = database();
        ShowcasePointRepository points = new ShowcasePointRepository(database.getConnection());
        PointVisitRepository visits = new PointVisitRepository(database.getConnection());
        DreamSessionRepository sessions = new DreamSessionRepository(database.getConnection());

        PlayerEligibilityService eligibility = new PlayerEligibilityService(config);
        ShowcasePointSelector selector = new ShowcasePointSelector();
        SafeLocationFinder safeLocationFinder = new SafeLocationFinder();
        DreamHopSequencer hopSequencer = new DreamHopSequencer(plugin, config, safeLocationFinder);
        DreamSessionService dreamSessions =
                new DreamSessionService(sessions, points, visits, selector, hopSequencer, config);
        DreamMessageService messages = new DreamMessageService(config);

        registerListeners(config, eligibility, dreamSessions, messages);
        registerCommand(points);
        BukkitTask periodicTask = scheduleTeleports(dreamSessions, eligibility, config.intervalTicks());

        return new DreamTpRuntime(periodicTask);
    }

    private LocalDatabase database() throws SQLException {
        LocalDatabase database = new LocalDatabase(plugin);
        new MigrationRunner(database.getConnection()).migrate();
        return database;
    }

    private void registerListeners(
            DreamTpConfig config,
            PlayerEligibilityService eligibility,
            DreamSessionService dreamSessions,
            DreamMessageService messages) {
        plugin.getServer().getPluginManager().registerEvents(
                new NewPlayerJoinListener(plugin, config, eligibility, dreamSessions, messages), plugin);
        plugin.getServer().getPluginManager().registerEvents(
                new DreamInteractionGuardListener(plugin, config, dreamSessions, messages), plugin);
    }

    private void registerCommand(ShowcasePointRepository points) {
        var command = plugin.getCommand("dream");
        if (command != null) {
            command.setExecutor(new DreamPointCommand(points));
        } else {
            plugin.getLogger().warning("Command dream is missing from plugin.yml");
        }
    }

    private BukkitTask scheduleTeleports(
            DreamSessionService dreamSessions, PlayerEligibilityService eligibility, long periodTicks) {
        return plugin.getServer().getScheduler().runTaskTimer(
                plugin, new PeriodicDreamTeleportJob(plugin, dreamSessions, eligibility), periodTicks, periodTicks);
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
