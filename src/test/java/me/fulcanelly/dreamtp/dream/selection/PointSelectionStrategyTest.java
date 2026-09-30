package me.fulcanelly.dreamtp.dream.selection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

class PointSelectionStrategyTest {

    private static ShowcasePoint point(long id) {
        return new ShowcasePoint(id, "p" + id, null, "world", 0, 64, 0, 0f, 0f);
    }

    private final List<ShowcasePoint> abc = List.of(point(1), point(2), point(3));

    @Test
    void finiteReturnsEachPointOnceThenExhausted() {
        var strategy = new FiniteRandomPointSelectionStrategy(new Random(7));
        Set<Long> visited = new HashSet<>();

        for (int i = 0; i < 3; i++) {
            PointSelectionResult result = strategy.select(new PointSelectionContext(abc, visited, null));

            assertFalse(result.isExhausted());
            assertTrue(visited.add(result.point().getId()), "repeated point " + result.point().getId());
        }

        assertEquals(Set.of(1L, 2L, 3L), visited);
        assertTrue(strategy.select(new PointSelectionContext(abc, visited, null)).isExhausted());
    }

    @Test
    void finiteOnlyOffersUnseenPoints() {
        var strategy = new FiniteRandomPointSelectionStrategy(new Random(1));

        for (int i = 0; i < 50; i++) {
            PointSelectionResult result = strategy.select(new PointSelectionContext(abc, Set.of(1L, 3L), null));

            assertEquals(2L, result.point().getId());
        }
    }

    @Test
    void finiteWithZeroPointsIsExhausted() {
        var strategy = new FiniteRandomPointSelectionStrategy();

        assertTrue(strategy.select(new PointSelectionContext(List.of(), Set.of(), null)).isExhausted());
    }

    @Test
    void finiteIgnoresVisitsToPointsThatNoLongerExist() {
        var strategy = new FiniteRandomPointSelectionStrategy(new Random(1));

        PointSelectionResult result = strategy.select(new PointSelectionContext(abc, Set.of(99L), null));

        assertFalse(result.isExhausted());
    }

    @Test
    void cyclicNeverRepeatsTheSamePointTwiceInARowWhenThereAreSeveral() {
        var strategy = new CyclicRandomPointSelectionStrategy(new Random(3));
        Long last = null;

        for (int i = 0; i < 500; i++) {
            long id = strategy.select(new PointSelectionContext(abc, Set.of(), last)).point().getId();

            assertTrue(last == null || id != last, "repeated " + id);
            last = id;
        }
    }

    @Test
    void cyclicNeverExhaustsEvenWhenEverythingWasVisited() {
        var strategy = new CyclicRandomPointSelectionStrategy(new Random(3));

        assertFalse(strategy.select(new PointSelectionContext(abc, Set.of(1L, 2L, 3L), 1L)).isExhausted());
    }

    @Test
    void cyclicWithASinglePointMayRepeatIt() {
        var strategy = new CyclicRandomPointSelectionStrategy(new Random(3));
        List<ShowcasePoint> only = List.of(point(5));

        assertEquals(5L, strategy.select(new PointSelectionContext(only, Set.of(5L), 5L)).point().getId());
    }

    @Test
    void cyclicWithZeroPointsIsExhausted() {
        var strategy = new CyclicRandomPointSelectionStrategy();

        assertTrue(strategy.select(new PointSelectionContext(List.of(), Set.of(), null)).isExhausted());
    }
}
