package me.fulcanelly.dreamtp.boot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.sql.SQLException;
import java.util.logging.Logger;

import org.bukkit.Server;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;

import me.fulcanelly.dreamtp.DreamTeleportPlugin;
import me.fulcanelly.dreamtp.persistence.LocalDatabase;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.support.BukkitRegistries;

@ExtendWith(BukkitRegistries.class)
class DreamTpBootstrapTest {

    @TempDir
    File dataFolder;

    private final DreamTeleportPlugin plugin = mock(DreamTeleportPlugin.class);
    private final PluginManager pluginManager = mock(PluginManager.class);

    @BeforeEach
    void setUp() {
        Server server = mock(Server.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(plugin.getDataFolder()).thenReturn(dataFolder);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("bootstrap-test"));
        when(server.getPluginManager()).thenReturn(pluginManager);
    }

    @Test
    void failureAfterTheDatabaseWasCreatedClosesIt() throws SQLException {
        doThrow(new IllegalStateException("cannot register")).when(pluginManager)
                .registerEvents(any(Listener.class), eq(plugin));

        try (MockedConstruction<LocalDatabase> databases = mockConstruction(LocalDatabase.class);
                MockedConstruction<MigrationRunner> migrations = mockConstruction(MigrationRunner.class)) {

            IllegalStateException failure =
                    assertThrows(IllegalStateException.class, () -> new DreamTpBootstrap(plugin).start());

            assertEquals("cannot register", failure.getMessage());
            assertEquals(1, databases.constructed().size());
            verify(databases.constructed().get(0)).close();
        }
    }

    @Test
    void failedMigrationClosesTheDatabaseToo() throws SQLException {
        try (MockedConstruction<LocalDatabase> databases = mockConstruction(LocalDatabase.class);
                MockedConstruction<MigrationRunner> migrations = mockConstruction(MigrationRunner.class,
                        (runner, context) -> doThrow(new SQLException("bad schema")).when(runner).migrate())) {

            SQLException failure = assertThrows(SQLException.class, () -> new DreamTpBootstrap(plugin).start());

            assertEquals("bad schema", failure.getMessage());
            verify(databases.constructed().get(0)).close();
        }
    }

    @Test
    void aFailureToCloseDoesNotMaskTheStartupFailure() throws SQLException {
        doThrow(new IllegalStateException("cannot register")).when(pluginManager)
                .registerEvents(any(Listener.class), eq(plugin));

        try (MockedConstruction<LocalDatabase> databases = mockConstruction(LocalDatabase.class,
                (database, context) -> doThrow(new SQLException("close failed")).when(database).close());
                MockedConstruction<MigrationRunner> migrations = mockConstruction(MigrationRunner.class)) {

            IllegalStateException failure =
                    assertThrows(IllegalStateException.class, () -> new DreamTpBootstrap(plugin).start());

            assertEquals("cannot register", failure.getMessage());
            assertEquals("close failed", failure.getSuppressed()[0].getMessage());
        }
    }
}
