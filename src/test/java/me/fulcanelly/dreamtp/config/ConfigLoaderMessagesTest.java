package me.fulcanelly.dreamtp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.logging.Logger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import me.fulcanelly.dreamtp.DreamTeleportPlugin;

/*
 * lang/ru.yml in the data folder was saved by an older version (no on-enter / on-exit yet)
 *    -> what it has stays as the admin left it (their edit of countdown, an emptied list)
 *    -> what it lacks comes from the copy inside the jar, so the new lines are not silent after an upgrade
 */
class ConfigLoaderMessagesTest {

    @TempDir
    File dataFolder;

    private final DreamTeleportPlugin plugin = mock(DreamTeleportPlugin.class);

    @BeforeEach
    void setUp() {
        when(plugin.getDataFolder()).thenReturn(dataFolder);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("lang-test"));
        when(plugin.getResource(anyString())).thenAnswer(invocation ->
                getClass().getResourceAsStream("/" + invocation.<String>getArgument(0)));
    }

    private MessageCatalog loadWith(String ruYaml) throws IOException {
        File lang = new File(dataFolder, "lang");
        lang.mkdirs();
        Files.writeString(new File(lang, "ru.yml").toPath(), ruYaml, StandardCharsets.UTF_8);
        return new ConfigLoader(plugin).loadMessages("ru");
    }

    @Test
    void linesAddedByALaterVersionComeFromTheJar() throws IOException {
        MessageCatalog messages = loadWith("""
                countdown: "Сейчас что-то произойдёт... ({seconds}с)"
                on-interrupt:
                  - "Проснись."
                """);

        assertFalse(messages.messageList("ru", "on-enter").isEmpty());
        assertFalse(messages.messageList("ru", "on-exit").isEmpty());
    }

    @Test
    void whatTheAdminSetStaysEvenAnEmptyList() throws IOException {
        MessageCatalog messages = loadWith("""
                countdown: "Тик-так ({seconds}с)"
                on-interrupt:
                  - "Только это."
                on-exit: []
                """);

        assertEquals("Тик-так ({seconds}с)", messages.message("ru", "countdown"));
        assertEquals(List.of("Только это."), messages.messageList("ru", "on-interrupt"));
        assertTrue(messages.messageList("ru", "on-exit").isEmpty(), "an emptied list stays silent");
        assertFalse(messages.messageList("ru", "on-enter").isEmpty());
    }
}
