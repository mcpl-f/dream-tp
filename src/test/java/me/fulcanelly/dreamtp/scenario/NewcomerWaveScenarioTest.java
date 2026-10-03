package me.fulcanelly.dreamtp.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.SharedDreams;
import me.fulcanelly.dreamtp.dream.finish.action.DreamExitAction;
import me.fulcanelly.dreamtp.dream.finish.condition.VisitLimitEndCondition;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;
import me.fulcanelly.dreamtp.dream.presentation.CountdownPresenter;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.NewcomerWaveRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.dream.schedule.DreamSchedule;
import me.fulcanelly.dreamtp.dream.selection.CyclicPointSelectionStrategy;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.support.FakeScheduler;
import me.fulcanelly.dreamtp.support.VisitLog;
import me.fulcanelly.dreamtp.teleport.DirectTeleportStrategy;
import me.fulcanelly.dreamtp.teleport.TeleportEffects;

/**
 * Newcomer waves end to end: real coordinator, schedule, selection and repositories (in-memory SQLite)
 * on a virtual clock where the player's playtime is the clock itself (they stay online).
 *
 * <pre>
 * join (0s)    -> intro:  visit 1 -> visit 2 -> limit reached -> back to normal play
 *              -> 3m of playtime: second: visit 1 -> visit 2 -> limit reached -> back to normal play
 *              -> no more automatic dreams
 * </pre>
 *
 * Waves: intro 0s / 2 visits, second 180s / 2 visits. Interval 30s + countdown 3s: the next teleport
 * comes 660 ticks after an arrival.
 */
class NewcomerWaveScenarioTest {

    private static final long DUE_TICKS = 30 * 20 + 3 * 20;
    private static final long SECOND_WAVE_TICKS = 180 * 20;

    private final FakeScheduler clock = new FakeScheduler();
    private final Player player = mock(Player.class);
    private final World world = mock(World.class);
    private final Server server = mock(Server.class);
    private final CountdownPresenter presenter = mock(CountdownPresenter.class);
    private final DreamExitAction exit = mock(DreamExitAction.class);

    private Connection connection;
    private DreamSessionRepository sessions;
    private NewcomerWaveRepository completedWaves;
    private PointVisitRepository visits;
    private UUID playerId;
    private DreamCoordinator dream;
    private int teleports;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        sessions = new DreamSessionRepository(connection);
        completedWaves = new NewcomerWaveRepository(connection);
        visits = new PointVisitRepository(connection);
        ShowcasePointRepository points = new ShowcasePointRepository(connection);
        points.insert("point/a", null, "admin", "world", 100, 64, 0, 0f, 0f);
        points.insert("point/b", null, "admin", "world", 200, 64, 0, 0f, 0f);

        playerId = UUID.randomUUID();
        when(world.getName()).thenReturn("world");
        when(server.getWorld("world")).thenReturn(world);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getName()).thenReturn("newbie");
        when(player.isOnline()).thenReturn(true);
        when(player.getLocation()).thenReturn(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        when(player.getStatistic(Statistic.PLAY_ONE_MINUTE)).thenAnswer(invocation -> (int) clock.now());
        when(player.teleport(any(Location.class))).thenAnswer(invocation -> {
            teleports++;
            return true;
        });

        NewcomerWaves waves = new NewcomerWaves(new NewcomerSettings(List.of(
                new NewcomerSettings.Wave(0, 2), new NewcomerSettings.Wave(180, 2))));
        dream = new DreamCoordinator(
                sessions, points, visits, completedWaves, waves, List.of(),
                new CyclicPointSelectionStrategy(true, 1, new Random(5)),
                new SharedDreams(SharedDreamsSettings.disabled(), visits, new Random()),
                List.of(new VisitLimitEndCondition(waves, 0, false)), new VisitLimitEndCondition(waves, 0, false), exit,
                new DirectTeleportStrategy(mock(TeleportEffects.class)),
                new DreamSchedule(
                        clock.plugin(), new ScheduleSettings(0, 30, 3, ScheduleSettings.CountdownDisplay.CHAT),
                        presenter),
                server, Logger.getLogger("wave-scenario"));
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    private Integer activeWave() throws SQLException {
        return sessions.findActive(playerId).map(DreamSession::getNewcomerWaveIndex).orElse(null);
    }

    @Test
    void wavesFollowEachOtherByPlaytimeAndThenTheAutomaticDreamsStop() throws SQLException {
        dream.onJoin(player);                           // playtime 0: intro is due at once
        assertEquals(1, teleports);
        assertEquals(0, activeWave());

        clock.advance(DUE_TICKS);                       // intro visit 2
        assertEquals(2, teleports);

        clock.advance(DUE_TICKS);                       // limit reached: back to normal play
        assertEquals(2, teleports);
        verify(exit, times(1)).finish(any(DreamContext.class));
        assertFalse(dream.isActive(player));
        assertNull(activeWave());
        assertEquals(Set.of(0), completedWaves.completedBy(playerId));

        clock.advance(SECOND_WAVE_TICKS - clock.now() - 1);
        assertEquals(2, teleports, "second must wait for 3 minutes of playtime");
        clock.advance(1);
        assertEquals(3, teleports);
        assertEquals(1, activeWave());

        clock.advance(DUE_TICKS);
        clock.advance(DUE_TICKS);
        assertEquals(4, teleports);
        assertEquals(Set.of(0, 1), completedWaves.completedBy(playerId));
        assertEquals(0, clock.pending(), "after the last wave nothing is scheduled any more");
        clock.advance(60 * 60 * 20);
        assertEquals(4, teleports);
    }

    @Test
    void everyChatLineOfAWaveCarriesItsVisitCounter() throws SQLException {
        dream.onJoin(player);                           // intro, visit 1 of 2
        clock.advance(DUE_TICKS - 3 * 20 + 20);         // the countdown before visit 2 started

        verify(presenter).show(player, 3, new VisitProgress(1, 2));

        clock.advance(DUE_TICKS);                       // visit 2 of 2: the countdown before the end
        verify(presenter).show(player, 3, new VisitProgress(2, 2));
        assertEquals(new VisitProgress(2, 2), dream.progress(player));
    }

    @Test
    void reconnectingAfterAFinishedWaveDoesNotRunItAgain() throws SQLException {
        dream.onJoin(player);
        clock.advance(2 * DUE_TICKS);                   // intro is over
        assertEquals(Set.of(0), completedWaves.completedBy(playerId));
        int teleportsAfterIntro = teleports;

        dream.onQuit(player);
        dream.onJoin(player);                           // reconnect before "second" is due
        clock.advance(SECOND_WAVE_TICKS - clock.now() - 1);

        assertEquals(teleportsAfterIntro, teleports);
        assertTrue(sessions.findActive(playerId).isEmpty());

        clock.advance(1);                               // now it is "second", not "intro" again
        assertEquals(1, activeWave());
    }

    /*
     * wave starts on join       -> visit 1: planned_wave
     *   its timer runs out      -> visit 2: timer
     * (another run) quit mid-wave, rejoin -> nothing at once; the next visit is the timer's
     */

    @Test
    void aWavesVisitsRememberWhatTriggeredThem() throws SQLException {
        dream.onJoin(player);
        clock.advance(DUE_TICKS);

        assertEquals(List.of("planned_wave", "timer"), VisitLog.reasons(connection, playerId));
    }

    @Test
    void theVisitAfterRejoiningAWaveIsLabelledByItsTimer() throws SQLException {
        dream.onJoin(player);
        dream.onQuit(player);

        dream.onJoin(player);
        clock.advance(DUE_TICKS);

        assertEquals(List.of("planned_wave", "timer"), VisitLog.reasons(connection, playerId));
    }

    /*
     * wave starts on join -> visit 1 -> the player leaves (bed bounces)
     *    -> the wave counts as completed and is not started again; the next one waits for its playtime
     */

    @Test
    void leavingAWaveEarlyCompletesItAndTheNextOneWaitsForItsPlaytime() throws SQLException {
        dream.onJoin(player);                           // intro, visit 1 of 2
        dream.leave(player);
        clock.advance(1);

        verify(exit, times(1)).finish(any(DreamContext.class));
        assertFalse(dream.isActive(player));
        assertEquals(Set.of(0), completedWaves.completedBy(playerId));

        clock.advance(SECOND_WAVE_TICKS - clock.now() - 1);
        assertEquals(1, teleports, "the intro must not start over");
        clock.advance(1);
        assertEquals(2, teleports);
        assertEquals(1, activeWave());
    }

    @Test
    void reconnectingMidWaveResumesItWithTheVisitsAlreadyDone() throws SQLException {
        dream.onJoin(player);                           // intro, visit 1 of 2
        dream.onQuit(player);

        dream.onJoin(player);                           // resumes where it was: nothing is teleported
        assertEquals(1, teleports);
        assertEquals(0, activeWave());
        assertEquals(new VisitProgress(1, 2), dream.progress(player));

        clock.advance(DUE_TICKS);                       // its timer: visit 2 of 2
        assertEquals(2, teleports);
        assertEquals(new VisitProgress(2, 2), dream.progress(player));

        clock.advance(DUE_TICKS);                       // then it ends
        assertEquals(Set.of(0), completedWaves.completedBy(playerId));
    }
}
