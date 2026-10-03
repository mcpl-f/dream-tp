package me.fulcanelly.dreamtp.dream.selection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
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

    private static PointSelectionContext visited(List<ShowcasePoint> points, Set<Long> visitedPointIds) {
        return new PointSelectionContext(points, visitedPointIds, List.of());
    }

    /** Points the dream was last at, newest first. */
    private PointSelectionContext after(Long... recentNewestFirst) {
        return new PointSelectionContext(abc, Set.of(), List.of(recentNewestFirst));
    }

    /*
     * finite, random order:   3 points -> each comes once, in any order -> then EXHAUSTED
     *                         only unvisited points are ever offered; visits to removed points are ignored
     */

    @Test
    void finiteReturnsEachPointOnceThenExhausted() {
        var strategy = new FinitePointSelectionStrategy(true, new Random(7));
        Set<Long> visited = new HashSet<>();

        for (int i = 0; i < 3; i++) {
            PointSelectionResult result = strategy.select(visited(abc, visited));

            assertFalse(result.isExhausted());
            assertTrue(visited.add(result.point().getId()), "repeated point " + result.point().getId());
        }

        assertEquals(Set.of(1L, 2L, 3L), visited);
        assertTrue(strategy.select(visited(abc, visited)).isExhausted());
    }

    @Test
    void finiteOnlyOffersUnseenPoints() {
        var strategy = new FinitePointSelectionStrategy(true, new Random(1));

        for (int i = 0; i < 50; i++) {
            assertEquals(2L, strategy.select(visited(abc, Set.of(1L, 3L))).point().getId());
        }
    }

    @Test
    void finiteWithZeroPointsIsExhausted() {
        assertTrue(new FinitePointSelectionStrategy(true).select(visited(List.of(), Set.of())).isExhausted());
    }

    @Test
    void finiteIgnoresVisitsToPointsThatNoLongerExist() {
        var strategy = new FinitePointSelectionStrategy(true, new Random(1));

        assertFalse(strategy.select(visited(abc, Set.of(99L))).isExhausted());
    }

    /*
     * finite, random-order: false     points 1 2 3 registered in that order
     *    nothing visited -> 1       1 visited -> 2       1 and 3 visited -> 2       all visited -> EXHAUSTED
     */

    @Test
    void finiteInOrderOffersTheFirstUnvisitedPointInRegistrationOrder() {
        var strategy = new FinitePointSelectionStrategy(false);
        Set<Long> visited = new HashSet<>();
        List<Long> order = new ArrayList<>();

        for (int i = 0; i < 3; i++) {
            long id = strategy.select(visited(abc, visited)).point().getId();
            order.add(id);
            visited.add(id);
        }

        assertEquals(List.of(1L, 2L, 3L), order);
        assertTrue(strategy.select(visited(abc, visited)).isExhausted());
        assertEquals(2L, strategy.select(visited(abc, Set.of(1L, 3L))).point().getId());
    }

    /*
     * cyclic, random order, ensure-last-points-uniq: N        points 1 2 3, the dream was last at 3, before that 2
     *    N = 0  -> anything, even 3 again
     *    N = 1  -> not 3
     *    N = 2  -> not 3 and not 2 -> only 1
     *    N = 5  -> cannot avoid 3 visits when 3 points exist -> avoids as many as possible: 3 and 2 -> only 1
     * one single point -> it repeats, there is nothing else
     */

    @Test
    void cyclicNeverRepeatsTheSamePointTwiceInARowWithTheDefaultOfOne() {
        var strategy = new CyclicPointSelectionStrategy(true, 1, new Random(3));
        Long last = null;

        for (int i = 0; i < 500; i++) {
            long id = strategy.select(last == null ? after() : after(last)).point().getId();

            assertTrue(last == null || id != last, "repeated " + id);
            last = id;
        }
    }

    @Test
    void cyclicAvoidsTheLastNVisits() {
        var strategy = new CyclicPointSelectionStrategy(true, 2, new Random(3));

        for (int i = 0; i < 50; i++) {
            assertEquals(1L, strategy.select(after(3L, 2L)).point().getId());
        }
    }

    @Test
    void cyclicWithALimitOfZeroMayPickAnything() {
        Set<Long> picked = new HashSet<>();

        for (long seed = 0; seed < 100; seed++) {
            picked.add(new CyclicPointSelectionStrategy(true, 0, new Random(seed)).select(after(3L)).point().getId());
        }

        assertEquals(Set.of(1L, 2L, 3L), picked);
    }

    @Test
    void cyclicAvoidsAsManyLastVisitsAsPossibleWhenTheLimitIsTooBig() {
        var strategy = new CyclicPointSelectionStrategy(true, 5, new Random(3));

        for (int i = 0; i < 50; i++) {
            assertEquals(1L, strategy.select(after(3L, 2L, 1L)).point().getId());
        }
    }

    @Test
    void cyclicNeverExhaustsEvenWhenEverythingWasVisited() {
        var strategy = new CyclicPointSelectionStrategy(true, 1, new Random(3));

        assertFalse(strategy.select(new PointSelectionContext(abc, Set.of(1L, 2L, 3L), List.of(1L))).isExhausted());
    }

    @Test
    void cyclicWithASinglePointMayRepeatIt() {
        var strategy = new CyclicPointSelectionStrategy(true, 1, new Random(3));
        List<ShowcasePoint> only = List.of(point(5));

        assertEquals(5L, strategy.select(new PointSelectionContext(only, Set.of(5L), List.of(5L))).point().getId());
    }

    @Test
    void cyclicWithZeroPointsIsExhausted() {
        assertTrue(new CyclicPointSelectionStrategy(true, 1).select(visited(List.of(), Set.of())).isExhausted());
        assertTrue(new CyclicPointSelectionStrategy(false, 1).select(visited(List.of(), Set.of())).isExhausted());
    }

    /*
     * cyclic, random-order: false      points 1 2 3 registered in that order
     *    been nowhere -> 1       last at 1 -> 2       last at 2 -> 3       last at 3 -> 1 (wraps)
     *    the point they were last at has been removed -> back to the first
     */

    @Test
    void cyclicInOrderGoesRoundInRegistrationOrder() {
        var strategy = new CyclicPointSelectionStrategy(false, 1);

        assertEquals(1L, strategy.select(after()).point().getId());
        assertEquals(2L, strategy.select(after(1L)).point().getId());
        assertEquals(3L, strategy.select(after(2L)).point().getId());
        assertEquals(1L, strategy.select(after(3L)).point().getId());
    }

    @Test
    void cyclicInOrderStartsOverWhenTheLastPointIsGone() {
        assertEquals(1L, new CyclicPointSelectionStrategy(false, 1).select(after(99L)).point().getId());
    }

    @Test
    void cyclicInOrderWithASinglePointKeepsReturningIt() {
        var strategy = new CyclicPointSelectionStrategy(false, 1);

        assertEquals(5L, strategy.select(new PointSelectionContext(List.of(point(5)), Set.of(), List.of(5L))).point().getId());
    }

    /*
     * how many of the dream's latest visits each selection wants to be told about
     *    finite: none     cyclic in order: the last one     cyclic at random: ensure-last-points-uniq
     */

    @Test
    void eachSelectionSaysHowManyRecentVisitsItNeeds() {
        assertEquals(0, new FinitePointSelectionStrategy(true).recentPointsNeeded());
        assertEquals(0, new FinitePointSelectionStrategy(false).recentPointsNeeded());
        assertEquals(1, new CyclicPointSelectionStrategy(false, 4).recentPointsNeeded());
        assertEquals(4, new CyclicPointSelectionStrategy(true, 4).recentPointsNeeded());
        assertEquals(0, new CyclicPointSelectionStrategy(true, 0).recentPointsNeeded());
    }
}
