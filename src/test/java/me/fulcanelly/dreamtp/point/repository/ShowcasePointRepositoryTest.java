package me.fulcanelly.dreamtp.point.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

class ShowcasePointRepositoryTest {

    private Connection connection;
    private ShowcasePointRepository repository;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        repository = new ShowcasePointRepository(connection);
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    @Test
    void locationWithYawAndPitchRoundTrips() throws SQLException {
        repository.insert("castle/main", null, "admin", "world_nether", 12.5, 64.0, -200.25, 91.5f, -12.25f);

        ShowcasePoint loaded = repository.findByKey("castle/main").orElseThrow();

        assertEquals("world_nether", loaded.getWorld());
        assertEquals(12.5, loaded.getX());
        assertEquals(64.0, loaded.getY());
        assertEquals(-200.25, loaded.getZ());
        assertEquals(91.5f, loaded.getYaw());
        assertEquals(-12.25f, loaded.getPitch());
    }

    @Test
    void descriptionRoundTrips() throws SQLException {
        repository.insert("castle/main", "The old castle", "admin", "world", 0, 64, 0, 0f, 0f);

        assertEquals("The old castle", repository.findByKey("castle/main").orElseThrow().getDescription());
    }

    @Test
    void descriptionIsOptional() throws SQLException {
        ShowcasePoint inserted = repository.insert("castle/main", null, "admin", "world", 0, 64, 0, 0f, 0f);

        assertNull(inserted.getDescription());
        assertNull(repository.findByKey("castle/main").orElseThrow().getDescription());
    }

    @Test
    void duplicateKeyIsRejectedAndKeepsTheOriginal() throws SQLException {
        repository.insert("castle/main", "first", "admin", "world", 1, 64, 1, 0f, 0f);

        var error = assertThrows(DuplicatePointKeyException.class,
                () -> repository.insert("castle/main", "second", "admin", "world", 2, 64, 2, 0f, 0f));

        assertTrue(error.getMessage().contains("castle/main"));
        assertEquals(1, repository.findAll().size());
        assertEquals("first", repository.findByKey("castle/main").orElseThrow().getDescription());
    }

    @Test
    void removeByKeyDeletesOnlyThatPoint() throws SQLException {
        repository.insert("castle/main", null, "admin", "world", 0, 64, 0, 0f, 0f);
        repository.insert("village/church", null, "admin", "world", 0, 64, 0, 0f, 0f);

        assertTrue(repository.removeByKey("castle/main"));
        assertFalse(repository.removeByKey("castle/main"));

        assertEquals(1, repository.findAll().size());
        assertEquals("village/church", repository.findAll().get(0).getKey());
    }
}
