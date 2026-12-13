package me.fulcanelly.dreamtp.boot;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.DreamTeleportPlugin;
import me.fulcanelly.dreamtp.config.ConfigLoader;
import me.fulcanelly.dreamtp.config.DreamTpConfig;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.FinishSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.PointSelectionSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.TeleportSettings;
import me.fulcanelly.dreamtp.config.MessageCatalog;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.SharedDreams;
import me.fulcanelly.dreamtp.dream.commands.DreamStartCommand;
import me.fulcanelly.dreamtp.dream.eligibility.BedBounceRitual;
import me.fulcanelly.dreamtp.dream.eligibility.FirstJoinEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.eligibility.PlayerEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.eligibility.PlaytimeEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.finish.condition.DreamEndCondition;
import me.fulcanelly.dreamtp.dream.finish.condition.PlaytimeEndCondition;
import me.fulcanelly.dreamtp.dream.finish.condition.VisitLimitEndCondition;
import me.fulcanelly.dreamtp.dream.finish.action.DreamExitAction;
import me.fulcanelly.dreamtp.dream.finish.action.ExitMessageAction;
import me.fulcanelly.dreamtp.dream.finish.action.ReturnToOriginAction;
import me.fulcanelly.dreamtp.dream.finish.action.StayAtLastPointAction;
import me.fulcanelly.dreamtp.dream.listeners.BedBounceListener;
import me.fulcanelly.dreamtp.dream.listeners.DreamInteractionListener;
import me.fulcanelly.dreamtp.dream.listeners.InteractionPolicy;
import me.fulcanelly.dreamtp.dream.listeners.PlayerJoinListener;
import me.fulcanelly.dreamtp.dream.listeners.PlayerQuitListener;
import me.fulcanelly.dreamtp.dream.presentation.CountdownPresenter;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.NewcomerWaveRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.dream.selection.CyclicPointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.selection.FinitePointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.selection.PointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;
import me.fulcanelly.dreamtp.persistence.LocalDatabase;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.commands.DreamPointCommands;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.teleport.DirectTeleportStrategy;
import me.fulcanelly.dreamtp.teleport.HopTeleportStrategy;
import me.fulcanelly.dreamtp.teleport.SafeLocationFinder;
import me.fulcanelly.dreamtp.teleport.TeleportEffects;
import me.fulcanelly.dreamtp.teleport.TeleportStrategy;

import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.LegacyPaperCommandManager;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Composes DreamTP's services and performs startup registrations.
 *
 * Kept as one flat sequence of construction + registration steps rather than a shared
 * context/service-locator: the wiring is small enough to read top to bottom, and an extra
 * registrar layer would only hide who gets what.
 */
@RequiredArgsConstructor
public final class DreamTpBootstrap {

    private final DreamTeleportPlugin plugin;

    public DreamTpRuntime start() throws SQLException {
        ConfigLoader configLoader = new ConfigLoader(plugin);
        DreamTpConfig config = configLoader.load();
        MessageCatalog catalog = configLoader.loadMessages(config.defaultLocale());

        LocalDatabase database = new LocalDatabase(plugin);
        DreamSchedule schedule = null;
        DreamCoordinator coordinator = null;
        try {
            new MigrationRunner(database.getConnection()).migrate();

            ShowcasePointRepository points = new ShowcasePointRepository(database.getConnection());
            PointVisitRepository visits = new PointVisitRepository(database.getConnection());
            DreamSessionRepository sessions = new DreamSessionRepository(database.getConnection());
            NewcomerWaveRepository completedWaves = new NewcomerWaveRepository(database.getConnection());

            NewcomerWaves waves = newcomerWaves(config);
            VisitLimitEndCondition visitLimit = visitLimit(config, waves);
            DreamMessageService messages = new DreamMessageService(catalog);
            schedule = new DreamSchedule(
                    plugin, config.schedule(), new CountdownPresenter(messages, config.schedule().countdownDisplay()));
            coordinator = new DreamCoordinator(
                    sessions,
                    points,
                    visits,
                    completedWaves,
                    waves,
                    joinEligibility(config.eligibility()),
                    selectionStrategy(config.pointSelection()),
                    new SharedDreams(config.sharedDreams(), visits, new Random()),
                    finishConditions(config.finish(), visitLimit),
                    visitLimit,
                    new ExitMessageAction(exitAction(config.finish()), messages),
                    teleportStrategy(config.teleport()),
                    schedule,
                    plugin.getServer(),
                    plugin.getLogger());

            registerListeners(config, coordinator, messages);
            registerCommands(points, coordinator);

            return new DreamTpRuntime(coordinator, schedule, database);
        } catch (RuntimeException | SQLException e) {
            // Whatever was created before the failure must not outlive it.
            try {
                if (schedule != null) {
                    schedule.cancelAll();
                }
                if (coordinator != null) {
                    coordinator.shutdown();
                }
            } finally {
                closeAfterFailure(database, e);
            }
            throw e;
        }
    }

    private void closeAfterFailure(LocalDatabase database, Exception startupFailure) {
        try {
            database.close();
        } catch (SQLException closeFailure) {
            startupFailure.addSuppressed(closeFailure);
        }
    }

    // The modes that qualify a player on join; waves and bed bounces have their own triggers.
    private List<PlayerEligibilityStrategy> joinEligibility(EligibilitySettings settings) {
        List<PlayerEligibilityStrategy> strategies = new ArrayList<>();
        if (settings.modes().contains(EligibilitySettings.Mode.FIRST_JOIN)) {
            strategies.add(new FirstJoinEligibilityStrategy());
        }
        if (settings.modes().contains(EligibilitySettings.Mode.PLAYTIME)) {
            strategies.add(new PlaytimeEligibilityStrategy(settings.maxPlaytimeHours()));
        }
        return strategies;
    }

    // Configured waves only count when eligibility.mode asks for them.
    private NewcomerWaves newcomerWaves(DreamTpConfig config) {
        boolean enabled = config.eligibility().modes().contains(EligibilitySettings.Mode.PLAYTIME_WAVES);
        return new NewcomerWaves(enabled ? config.newcomer() : new NewcomerSettings(List.of()));
    }

    private PointSelectionStrategy selectionStrategy(PointSelectionSettings settings) {
        return switch (settings.mode()) {
            case FINITE -> new FinitePointSelectionStrategy(settings.randomOrder());
            case CYCLIC -> new CyclicPointSelectionStrategy(settings.randomOrder(), settings.ensureLastPointsUniq());
        };
    }

    // A wave's own visits, or the global max-visits for every other dream (none when it is not configured).
    private VisitLimitEndCondition visitLimit(DreamTpConfig config, NewcomerWaves waves) {
        FinishSettings finish = config.finish();
        return new VisitLimitEndCondition(
                waves,
                finish.modes().contains(FinishSettings.Mode.MAX_VISITS) ? finish.maxVisits() : 0,
                config.pointSelection().mode() == PointSelectionSettings.Mode.FINITE);
    }

    // Running out of points needs no condition: finite selection reports EXHAUSTED itself.
    private List<DreamEndCondition> finishConditions(FinishSettings settings, VisitLimitEndCondition visitLimit) {
        List<DreamEndCondition> conditions = new ArrayList<>();
        if (settings.modes().contains(FinishSettings.Mode.PLAYTIME)) {
            conditions.add(new PlaytimeEndCondition(settings.maxPlaytimeHours()));
        }
        conditions.add(visitLimit);
        return conditions;
    }

    private DreamExitAction exitAction(FinishSettings settings) {
        return switch (settings.exitMode()) {
            case RETURN_ORIGIN -> new ReturnToOriginAction(plugin.getServer());
            case STAY -> new StayAtLastPointAction();
        };
    }

    private TeleportStrategy teleportStrategy(TeleportSettings settings) {
        TeleportEffects effects = new TeleportEffects(settings.effects());
        return switch (settings.mode()) {
            case DIRECT -> new DirectTeleportStrategy(effects);
            case HOP -> new HopTeleportStrategy(plugin, settings.hop(), effects, new SafeLocationFinder());
        };
    }

    private void registerListeners(
            DreamTpConfig config, DreamCoordinator coordinator, DreamMessageService messages) {
        plugin.getServer().getPluginManager().registerEvents(new PlayerJoinListener(coordinator), plugin);
        plugin.getServer().getPluginManager().registerEvents(new PlayerQuitListener(coordinator), plugin);
        if (config.eligibility().modes().contains(EligibilitySettings.Mode.BED_BOUNCES_ENTRY)
                && config.bedBounces().enabled()) {
            BedBounceRitual ritual = new BedBounceRitual(config.bedBounces().count(), config.bedBounces().maxGapMillis());
            plugin.getServer().getPluginManager().registerEvents(
                    new BedBounceListener(coordinator, ritual, messages, System::currentTimeMillis), plugin);
        }
        plugin.getServer().getPluginManager().registerEvents(
                new DreamInteractionListener(
                        plugin, new InteractionPolicy(config.interaction()), coordinator, messages),
                plugin);
    }

    private void registerCommands(ShowcasePointRepository points, DreamCoordinator coordinator) {
        var manager = LegacyPaperCommandManager.createNative(plugin, ExecutionCoordinator.simpleCoordinator());
        new DreamPointCommands(points).register(manager);
        new DreamStartCommand(coordinator, plugin.getServer()).register(manager);
    }
}
