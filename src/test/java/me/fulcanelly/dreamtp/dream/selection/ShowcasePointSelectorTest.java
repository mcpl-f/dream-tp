package me.fulcanelly.dreamtp.dream.selection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

class ShowcasePointSelectorTest {

    private static ShowcasePoint point(long id) {
        return new ShowcasePoint(id, "p" + id, null, "world", 0, 64, 0, 0f, 0f);
    }

    @Test
    void neverRepeatsExcludedPointWhenAlternativesExist() {
        var selector = new ShowcasePointSelector(new Random(1));
        var points = List.of(point(1), point(2));

        for (int i = 0; i < 20; i++) {
            var picked = selector.select(points, Map.of(), 1L);
            assertTrue(picked.isPresent());
            assertEquals(2L, picked.get().getId());
        }
    }

    @Test
    void fallsBackToExcludedPointWhenItIsTheOnlyOne() {
        var selector = new ShowcasePointSelector(new Random(1));
        var picked = selector.select(List.of(point(1)), Map.of(), 1L);

        assertTrue(picked.isPresent());
        assertEquals(1L, picked.get().getId());
    }

    @Test
    void heavilyVisitedPointIsPickedLessOften() {
        var selector = new ShowcasePointSelector(new Random(42));
        var points = List.of(point(1), point(2));
        var visits = Map.of(1L, 50);

        long pickedUnvisited = 0;
        int trials = 200;
        for (int i = 0; i < trials; i++) {
            if (selector.select(points, visits, null).get().getId() == 2L) {
                pickedUnvisited++;
            }
        }

        assertTrue(pickedUnvisited > trials * 0.9, "expected the unvisited point to dominate selection");
    }
}
