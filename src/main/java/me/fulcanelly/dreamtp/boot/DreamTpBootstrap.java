package me.fulcanelly.dreamtp.boot;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.DreamTeleportPlugin;
import me.fulcanelly.dreamtp.config.ConfigLoader;
import me.fulcanelly.dreamtp.config.DreamTpConfig;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.FinishSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.PointSelectionSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.TeleportSettings;
import me.fulcanelly.dreamtp.config.MessageCatalog;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.eligibility.FirstJoinEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.eligibility.PlayerEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.eligibility.PlaytimeEligibilityStrategy;
import me.fulcanelly.dreamtp.dream.finish.condition.DreamEndCondition;
import me.fulcanelly.dreamtp.dream.finish.condition.PlaytimeEndCondition;
import me.fulcanelly.dreamtp.dream.finish.condition.VisitLimitEndCondition;
import me.fulcanelly.dreamtp.dream.finish.action.DreamExitAction;
import me.fulcanelly.dreamtp.dream.finish.action.ReturnToOriginAction;
import me.fulcanelly.dreamtp.dream.finish.action.StayAtLastPointAction;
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
import me.fulcanelly.dreamtp.dream.selection.CyclicRandomPointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.selection.FiniteRandomPointSelectionStrategy;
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

/**
 * Composes DreamTP's services and performs startup registrations.
 *
 * Kept as one flat sequence of construction + registration steps rather than a shared
 * context/service-locator - see trust-me-bro/plan.md's "Structure Note" for why that's the
 * right call for a plugin this size.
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

            NewcomerWaves waves = new NewcomerWaves(config.newcomer());
            DreamMessageService messages = new DreamMessageService(catalog);
            schedule = new DreamSchedule(
                    plugin, config.schedule(), new CountdownPresenter(messages, config.schedule().countdownDisplay()));
            coordinator = new DreamCoordinator(
                    sessions,
                    points,
                    visits,
                    completedWaves,
                    waves,
                    eligibilityStrategy(config.eligibility()),
                    selectionStrategy(config.pointSelection()),
                    finishConditions(config.finish(), waves),
                    exitAction(config.finish()),
                    teleportStrategy(config.teleport()),
                    schedule,
                    plugin.getServer(),
                    plugin.getLogger());

            registerListeners(config, coordinator, messages);
            registerCommands(points);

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

    private PlayerEligibilityStrategy eligibilityStrategy(EligibilitySettings settings) {
        return switch (settings.mode()) {
            case FIRST_JOIN -> new FirstJoinEligibilityStrategy();
            case PLAYTIME -> new PlaytimeEligibilityStrategy(settings.maxPlaytimeHours());
        };
    }

    private PointSelectionStrategy selectionStrategy(PointSelectionSettings settings) {
        return switch (settings.mode()) {
            case FINITE -> new FiniteRandomPointSelectionStrategy();
            case CYCLIC -> new CyclicRandomPointSelectionStrategy();
        };
    }

    // Running out of points needs no condition: finite selection reports EXHAUSTED itself.
    // The visit limit only ever matches newcomer waves, so it is harmless without them.
    private List<DreamEndCondition> finishConditions(FinishSettings settings, NewcomerWaves waves) {
        List<DreamEndCondition> conditions = new ArrayList<>();
        if (settings.mode() == FinishSettings.Mode.PLAYTIME) {
            conditions.add(new PlaytimeEndCondition(settings.maxPlaytimeHours()));
        }
        conditions.add(new VisitLimitEndCondition(waves));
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
        plugin.getServer().getPluginManager().registerEvents(
                new DreamInteractionListener(
                        plugin, new InteractionPolicy(config.interaction()), coordinator, messages),
                plugin);
    }

    private void registerCommands(ShowcasePointRepository points) {
        var manager = LegacyPaperCommandManager.createNative(plugin, ExecutionCoordinator.simpleCoordinator());
        new DreamPointCommands(points).register(manager);
    }
}
