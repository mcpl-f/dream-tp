package me.fulcanelly.dreamtp.dream.wave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;

/*
 * Waves: 0 = intro (0m, 3 visits), 1 = second (3m, 3 visits), 2 = third (10m, 3 visits)
 *
 * playtime 0m  -> intro    -> completed
 * playtime 3m  -> second   -> completed
 * playtime 10m -> third    -> completed
 *              -> no more automatic dreams
 */
class NewcomerWavesTest {

    private static final long MINUTE = 20L * 60L;

    private final NewcomerWaves waves = new NewcomerWaves(new NewcomerSettings(List.of(
            new NewcomerSettings.Wave(0, 3),
            new NewcomerSettings.Wave(3 * 60, 3),
            new NewcomerSettings.Wave(10 * 60, 3))));

    private int dueAt(long minutes, Set<Integer> completed) {
        return waves.nextDue(minutes * MINUTE, completed).orElseThrow().index();
    }

    @Test
    void wavesComeOneByOneAsPlaytimeGrows() {
        assertEquals(0, dueAt(0, Set.of()));
        assertEquals(1, dueAt(3, Set.of(0)));
        assertEquals(2, dueAt(10, Set.of(0, 1)));
        assertTrue(waves.nextDue(60 * MINUTE, Set.of(0, 1, 2)).isEmpty());
        assertTrue(waves.nextPending(Set.of(0, 1, 2)).isEmpty());
    }

    @Test
    void aWaveIsNotDueBeforeItsPlaytime() {
        assertTrue(waves.nextDue(2 * MINUTE, Set.of(0)).isEmpty());
        assertEquals(1, waves.nextPending(Set.of(0)).orElseThrow().index());
    }

    @Test
    void aCompletedWaveIsNeverShownAgain() {
        assertEquals(1, dueAt(5, Set.of(0)));
        assertEquals(0, dueAt(5, Set.of(1)));    // only what is stored as completed counts
    }

    /*
     * playtime = 11m
     * intro  = done
     * second = pending
     * third  = pending
     *    -> start second
     */

    @Test
    void aMissedWaveIsShownBeforeALaterOne() {
        assertEquals(1, dueAt(11, Set.of(0)));
    }

    @Test
    void eachWaveHasItsOwnVisitCount() {
        NewcomerWaves mixed = new NewcomerWaves(new NewcomerSettings(List.of(
                new NewcomerSettings.Wave(0, 2), new NewcomerSettings.Wave(60, 5))));

        assertEquals(2, mixed.nextPending(Set.of()).orElseThrow().visits());
        assertEquals(5, mixed.nextPending(Set.of(0)).orElseThrow().visits());
    }

    /*
     * dream_sessions.newcomer_wave_index = 1  -> wave "second"
     * dream_sessions.newcomer_wave_index = null -> not a newcomer wave
     */

    @Test
    void aDreamIsTiedToItsWaveByIndexAndAManualDreamToNone() {
        OriginalPosition origin = new OriginalPosition("world", 0, 64, 0, 0f, 0f);

        Optional<NewcomerWave> second = waves.waveOf(new DreamSession(UUID.randomUUID(), origin, 1, 0));
        Optional<NewcomerWave> manual = waves.waveOf(new DreamSession(UUID.randomUUID(), origin));

        assertEquals(3 * 60 * 20L, second.orElseThrow().atPlaytimeTicks());
        assertTrue(manual.isEmpty());
    }

    @Test
    void withoutConfiguredWavesTheFeatureIsOff() {
        NewcomerWaves none = new NewcomerWaves(new NewcomerSettings(List.of()));

        assertFalse(none.isEnabled());
        assertTrue(none.nextPending(Set.of()).isEmpty());
    }
}
