package me.fulcanelly.dreamtp.point.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ShowcasePointTest {

    @ParameterizedTest
    @ValueSource(strings = {"castle", "castle/main", "village/church", "Castle/Main", "a/b/c"})
    void acceptsEnglishLettersSeparatedBySlashes(String key) {
        assertTrue(ShowcasePoint.isValidKey(key));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "castle main", " castle", "castle ", "/castle", "castle/", "castle//main",
            "castle1", "castle-main", "castle_main", "замок", "château",
    })
    void rejectsEverythingElse(String key) {
        assertFalse(ShowcasePoint.isValidKey(key));
    }
}
