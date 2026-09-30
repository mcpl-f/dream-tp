package me.fulcanelly.dreamtp.point.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;

class DreamPointCommandsTest {

    private Connection connection;
    private ShowcasePointRepository points;
    private CommandManager<CommandSender> manager;
    private final Player admin = mock(Player.class);

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        points = new ShowcasePointRepository(connection);

        manager = new CommandManager<>(
                ExecutionCoordinator.simpleCoordinator(), CommandRegistrationHandler.nullCommandRegistrationHandler()) {
            @Override
            public boolean hasPermission(CommandSender sender, String permission) {
                return true;
            }
        };
        new DreamPointCommands(points).register(manager);
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    private List<String> suggest(String input) {
        return manager.suggestionFactory().suggestImmediately(admin, input).list().stream()
                .map(Suggestion::suggestion)
                .toList();
    }

    @Test
    void suggestsSubcommandsAfterDream() {
        List<String> suggestions = suggest("dream ");

        assertTrue(suggestions.containsAll(List.of("add", "remove", "list")), suggestions.toString());
    }

    @Test
    void suggestsExistingKeysForRemove() throws SQLException {
        points.insert("castle/main", null, "admin", "world", 0, 64, 0, 0f, 0f);
        points.insert("village/church", null, "admin", "world", 0, 64, 0, 0f, 0f);

        assertEquals(List.of("castle/main", "village/church"), suggest("dream remove "));
    }

    @Test
    void suggestsNothingForRemoveWhenNoPointsExist() {
        assertTrue(suggest("dream remove ").isEmpty());
    }

    @Test
    void doesNotSuggestKeysForAdd() throws SQLException {
        points.insert("castle/main", null, "admin", "world", 0, 64, 0, 0f, 0f);

        assertTrue(suggest("dream add ").isEmpty());
    }
}
