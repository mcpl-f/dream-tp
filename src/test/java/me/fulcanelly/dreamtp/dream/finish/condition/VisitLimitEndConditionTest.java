package me.fulcanelly.dreamtp.dream.finish.condition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;

/*
 * wave of 2 visits (its own number):               arrived 0 -> goes on
 *                                                   arrived 1 -> goes on
 *                                                   arrived 2 -> ends
 *
 * global max-visits 3 (any dream that is not a wave):   arrived 2 -> goes on, arrived 3 -> ends
 * no global limit:                                      such a dream never ends by visits
 * a wave keeps its own number, whatever the global one is
 *
 * the total shown as "(visit/total)":  a wave -> its visits
 *                                       global -> the limit, but with finite selection never more than the points
 */
class VisitLimitEndConditionTest {

    private final OriginalPosition origin = new OriginalPosition("world", 0, 64, 0, 0f, 0f);

    private VisitLimitEndCondition condition(int globalMaxVisits, boolean cappedByPoints) {
        return new VisitLimitEndCondition(
                new NewcomerWaves(new NewcomerSettings(List.of(new NewcomerSettings.Wave(0, 2)))),
                globalMaxVisits, cappedByPoints);
    }

    private DreamSession wave(int visitsDone) {
        return new DreamSession(UUID.randomUUID(), origin, 0, visitsDone);
    }

    private DreamSession notAWave(int visitsDone) {
        return new DreamSession(UUID.randomUUID(), origin, null, visitsDone);
    }

    private boolean ends(VisitLimitEndCondition condition, DreamSession session) {
        return condition.shouldEnd(new DreamContext(mock(Player.class), session));
    }

    @Test
    void waveEndsOnceItsVisitsAreDone() {
        VisitLimitEndCondition condition = condition(0, false);

        assertFalse(ends(condition, wave(0)));
        assertFalse(ends(condition, wave(1)));
        assertTrue(ends(condition, wave(2)));
    }

    @Test
    void dreamThatIsNotAWaveNeverEndsByVisitsWithoutAGlobalLimit() {
        assertFalse(ends(condition(0, false), notAWave(50)));
    }

    @Test
    void dreamThatIsNotAWaveEndsAtTheGlobalLimit() {
        VisitLimitEndCondition condition = condition(3, false);

        assertFalse(ends(condition, notAWave(2)));
        assertTrue(ends(condition, notAWave(3)));
    }

    @Test
    void aWaveKeepsItsOwnNumberWhateverTheGlobalLimitIs() {
        VisitLimitEndCondition condition = condition(5, false);

        assertTrue(ends(condition, wave(2)));
        assertEquals(OptionalInt.of(2), condition.limitOf(wave(0)));
    }

    @Test
    void totalIsTheLimitAndNothingWithoutOne() {
        assertEquals(OptionalInt.of(5), condition(5, false).totalOf(notAWave(0), () -> 3));
        assertEquals(OptionalInt.empty(), condition(0, true).totalOf(notAWave(0), () -> 3));
    }

    @Test
    void totalIsCappedByThePointsOnlyForTheGlobalLimitWithFiniteSelection() {
        VisitLimitEndCondition condition = condition(5, true);

        assertEquals(OptionalInt.of(3), condition.totalOf(notAWave(0), () -> 3));
        assertEquals(OptionalInt.of(5), condition.totalOf(notAWave(0), () -> 8), "enough points: the limit as set");
        assertEquals(OptionalInt.of(2), condition.totalOf(wave(0), () -> 1), "a wave's own number is never capped");
    }

    @Test
    void thePointsAreOnlyCountedWhenTheTotalCanBeCappedByThem() {
        java.util.function.IntSupplier mustNotBeAsked = () -> {
            throw new AssertionError("the registered points were looked up for nothing");
        };

        condition(5, false).totalOf(notAWave(0), mustNotBeAsked);
        condition(0, true).totalOf(notAWave(0), mustNotBeAsked);
        condition(5, true).totalOf(wave(0), mustNotBeAsked);
    }
}
