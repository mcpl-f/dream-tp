package me.fulcanelly.dreamtp.dream.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.persistence.MigrationRunner;

/*
 * wave 0 completed -> stored
 * wave 0 completed again (reconnect, restart) -> still stored once
 * wave 1 completed -> {0, 1}
 */
class NewcomerWaveRepositoryTest {

    private final UUID playerId = UUID.randomUUID();

    private Connection connection;
    private NewcomerWaveRepository repository;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        repository = new NewcomerWaveRepository(connection);
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    @Test
    void newPlayerHasCompletedNothing() throws SQLException {
        assertTrue(repository.completedBy(playerId).isEmpty());
    }

    @Test
    void completedWavesAreRememberedByIndex() throws SQLException {
        repository.markCompleted(playerId, 0);
        repository.markCompleted(playerId, 1);

        assertEquals(Set.of(0, 1), repository.completedBy(playerId));
    }

    @Test
    void completingAWaveTwiceIsHarmless() throws SQLException {
        repository.markCompleted(playerId, 0);
        repository.markCompleted(playerId, 0);

        assertEquals(Set.of(0), repository.completedBy(playerId));
    }

    @Test
    void playersAreIndependent() throws SQLException {
        repository.markCompleted(playerId, 0);

        assertTrue(repository.completedBy(UUID.randomUUID()).isEmpty());
    }
}
