package me.fulcanelly.dreamtp.dream.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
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
}
