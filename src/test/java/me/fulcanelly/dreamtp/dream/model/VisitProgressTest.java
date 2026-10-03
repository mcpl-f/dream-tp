package me.fulcanelly.dreamtp.dream.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/*
 * chat line of a dream with a known total:  "Wake up."  ->  "(2/3): Wake up."
 * chat line of any other dream:             "Wake up."  ->  "Wake up."
 */
class VisitProgressTest {

    @Test
    void lineIsPrefixedWithVisitXOfY() {
        assertEquals("(2/3): Wake up.", VisitProgress.of(2, 3).prefixed("Wake up."));
    }

    @Test
    void dreamWithoutATotalLeavesTheLineAlone() {
        assertEquals("Wake up.", VisitProgress.none().prefixed("Wake up."));
    }

    @Test
    void beforeTheFirstArrivalThePlayerIsAlreadyOnVisitOne() {
        assertEquals(new VisitProgress(1, 3), VisitProgress.of(0, 3));
    }

    @Test
    void theCounterNeverPassesTheTotal() {
        assertEquals(new VisitProgress(3, 3), VisitProgress.of(5, 3));
    }
}
