package me.fulcanelly.dreamtp.dream.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import me.fulcanelly.dreamtp.config.MessageCatalog;

/*
 * on-interrupt / on-enter / on-exit: each is a list in lang/<locale>.yml and every call says one line of it, at random
 *    -> a missing or empty list says "" (the callers then send nothing)
 *    -> both shipped languages have all three lists filled
 */
class DreamMessageServiceTest {

    private final Player player = mock(Player.class);

    private DreamMessageService serviceWith(String yaml) throws Exception {
        YamlConfiguration lang = new YamlConfiguration();
        lang.loadFromString(yaml);
        return new DreamMessageService(new MessageCatalog("en", Map.of("en", lang)));
    }

    @Test
    void everyKindOfLineIsPickedFromItsOwnList() throws Exception {
        DreamMessageService service = serviceWith("""
                on-interrupt: ["i1", "i2"]
                on-enter: ["e1", "e2"]
                on-exit: ["x1", "x2"]
                """);
        Set<String> interrupts = new HashSet<>();
        Set<String> enters = new HashSet<>();
        Set<String> exits = new HashSet<>();

        for (int i = 0; i < 200; i++) {
            interrupts.add(service.randomOnInterrupt(player));
            enters.add(service.randomOnEnter(player));
            exits.add(service.randomOnExit(player));
        }

        assertEquals(Set.of("i1", "i2"), interrupts);
        assertEquals(Set.of("e1", "e2"), enters);
        assertEquals(Set.of("x1", "x2"), exits);
    }

    @Test
    void aMissingListSaysNothing() throws Exception {
        DreamMessageService service = serviceWith("countdown: \"x\"");

        assertEquals("", service.randomOnEnter(player));
        assertEquals("", service.randomOnExit(player));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void shippedLanguagesHaveEveryListFilled(String locale) throws Exception {
        YamlConfiguration lang = new YamlConfiguration();
        try (InputStream in = getClass().getResourceAsStream("/lang/" + locale + ".yml")) {
            lang.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }

        for (String key : List.of("on-interrupt", "on-enter", "on-exit")) {
            List<String> lines = lang.getStringList(key);
            assertFalse(lines.isEmpty(), locale + ": " + key + " has no lines");
            assertTrue(lines.stream().noneMatch(String::isBlank), locale + ": " + key + " has a blank line");
        }
    }
}
