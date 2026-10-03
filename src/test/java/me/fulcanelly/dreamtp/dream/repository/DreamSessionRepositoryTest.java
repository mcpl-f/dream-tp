package me.fulcanelly.dreamtp.dream.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;

class DreamSessionRepositoryTest {

    private final UUID playerId = UUID.randomUUID();
    private final OriginalPosition origin = new OriginalPosition("world_nether", 12.5, 70.0, -3.25, 45f, -10f);

    private Connection connection;
    private DreamSessionRepository repository;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        repository = new DreamSessionRepository(connection);
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    @Test
    void savedActiveDreamRoundTripsAsACommittedSession() throws SQLException {
        repository.start(new DreamSession(playerId, origin));

        DreamSession loaded = repository.findActive(playerId).orElseThrow();

        assertEquals(playerId, loaded.getPlayerId());
        assertEquals(origin, loaded.getOriginal());
        assertTrue(loaded.isCommitted());
    }

    @Test
    void endedDreamIsNoLongerActive() throws SQLException {
        repository.start(new DreamSession(playerId, origin));

        repository.end(playerId);

        assertTrue(repository.findActive(playerId).isEmpty());
    }

    @Test
    void unknownPlayerHasNoDream() throws SQLException {
        assertTrue(repository.findActive(UUID.randomUUID()).isEmpty());
    }

    @Test
    void dreamsOfDifferentPlayersAreIndependent() throws SQLException {
        UUID other = UUID.randomUUID();
        repository.start(new DreamSession(playerId, origin));
        repository.start(new DreamSession(other, new OriginalPosition("world", 0, 64, 0, 0f, 0f)));

        repository.end(playerId);

        assertTrue(repository.findActive(playerId).isEmpty());
        assertTrue(repository.findActive(other).isPresent());
    }

    /*
     * wave dream:    start(wave 1) -> arrival -> arrival -> findActive = wave 1, 2 visits done
     * manual dream:  start(no wave) -> findActive = no wave (newcomer_wave_index null)
     */

    @Test
    void waveIndexAndVisitCountSurviveAQuitOrRestart() throws SQLException {
        repository.start(new DreamSession(playerId, origin, 1, 0));
        repository.recordArrival(playerId);
        repository.recordArrival(playerId);

        DreamSession loaded = repository.findActive(playerId).orElseThrow();

        assertEquals(1, loaded.getNewcomerWaveIndex());
        assertEquals(2, loaded.getVisitsDone());
    }

    @Test
    void manualDreamHasNoWaveIndex() throws SQLException {
        repository.start(new DreamSession(playerId, origin));

        DreamSession loaded = repository.findActive(playerId).orElseThrow();

        assertNull(loaded.getNewcomerWaveIndex());
        assertEquals(0, loaded.getVisitsDone());
    }

    @Test
    void aNewDreamStartsCountingFromZeroAgain() throws SQLException {
        repository.start(new DreamSession(playerId, origin, 0, 0));
        repository.recordArrival(playerId);
        repository.end(playerId);

        repository.start(new DreamSession(playerId, origin, 1, 0));

        assertEquals(0, repository.findActive(playerId).orElseThrow().getVisitsDone());
    }

    /*
     * dream 1: start -> arrival -> end              (a finished dream stays in the table, just inactive)
     * dream 2: start                                 -> its own row and id; dream 1 is not touched any more
     * only the active dream is ever updated; a player never has two active ones
     */

    @Test
    void everyDreamIsItsOwnRowAndAFinishedOneIsKept() throws SQLException {
        long first = repository.start(new DreamSession(playerId, origin, 0, 0));
        repository.recordArrival(playerId);
        repository.end(playerId);

        long second = repository.start(new DreamSession(playerId, origin, 1, 0));
        repository.recordArrival(playerId);
        repository.recordArrival(playerId);

        assertNotEquals(first, second);
        assertEquals(second, repository.findActive(playerId).orElseThrow().getId());
        assertEquals(List.of(false, true), activeFlagsOf(playerId));
        assertEquals(List.of(1, 2), visitsDoneOf(playerId), "the finished dream keeps its own count");
    }

    @Test
    void aLeftOverActiveDreamIsClosedNotOverwrittenWhenANewOneStarts() throws SQLException {
        long first = repository.start(new DreamSession(playerId, origin));

        long second = repository.start(new DreamSession(playerId, origin));

        assertNotEquals(first, second);
        assertEquals(List.of(false, true), activeFlagsOf(playerId));
    }

    @Test
    void aSecondActiveDreamOfOnePlayerIsRejectedByTheDatabaseItself() throws SQLException {
        repository.start(new DreamSession(playerId, origin));

        assertThrows(SQLException.class, () -> connection.createStatement().executeUpdate(
                "INSERT INTO dream_sessions(player_uuid, original_world, original_x, original_y, original_z, "
                        + "original_yaw, original_pitch, active, started_at) "
                        + "VALUES ('" + playerId + "', 'world', 0, 0, 0, 0, 0, 1, 0)"));
    }

    @Test
    void endingOnlyTouchesTheActiveDream() throws SQLException {
        repository.start(new DreamSession(playerId, origin));
        repository.end(playerId);
        repository.start(new DreamSession(playerId, origin));
        repository.recordArrival(playerId);

        repository.end(playerId);

        assertEquals(List.of(false, false), activeFlagsOf(playerId));
        assertEquals(List.of(0, 1), visitsDoneOf(playerId));
    }

    private List<Boolean> activeFlagsOf(UUID player) throws SQLException {
        List<Boolean> flags = new ArrayList<>();
        try (var statement = connection.prepareStatement(
                "SELECT active FROM dream_sessions WHERE player_uuid = ? ORDER BY id")) {
            statement.setString(1, player.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    flags.add(rows.getInt("active") == 1);
                }
            }
        }
        return flags;
    }

    private List<Integer> visitsDoneOf(UUID player) throws SQLException {
        List<Integer> counts = new ArrayList<>();
        try (var statement = connection.prepareStatement(
                "SELECT visits_done FROM dream_sessions WHERE player_uuid = ? ORDER BY id")) {
            statement.setString(1, player.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    counts.add(rows.getInt("visits_done"));
                }
            }
        }
        return counts;
    }
}
