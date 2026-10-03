package me.fulcanelly.dreamtp.dream.eligibility;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.eligibility.BedBounceRitual.Bed;

/*
 * count 3, max gap 1000ms:
 *
 * bounce A (0ms) -> bounce A (600ms) -> bounce A (1200ms) -> enter Dream
 *
 * reset (the count starts over):
 *   gap too large   (bounce A, 1500ms later bounce A)
 *   OR different bed (bounce A, bounce B)
 *   OR the player landed elsewhere (reset)
 */
class BedBounceRitualTest {

    private final UUID player = UUID.randomUUID();
    private final Bed bedA = new Bed("world", 10, 64, 10);
    private final Bed bedB = new Bed("world", 14, 64, 10);
    private final BedBounceRitual ritual = new BedBounceRitual(3, 1000);

    @Test
    void quickBouncesOnOneBedCompleteTheRitualOnTheLastOne() {
        assertFalse(ritual.bounce(player, bedA, 0));
        assertFalse(ritual.bounce(player, bedA, 600));
        assertTrue(ritual.bounce(player, bedA, 1200));
    }

    @Test
    void aGapExactlyAsLongAsAllowedStillCounts() {
        ritual.bounce(player, bedA, 0);
        ritual.bounce(player, bedA, 1000);

        assertTrue(ritual.bounce(player, bedA, 2000));
    }

    @Test
    void aTooLongPauseMakesTheNextBounceTheFirstAgain() {
        ritual.bounce(player, bedA, 0);
        ritual.bounce(player, bedA, 500);

        assertFalse(ritual.bounce(player, bedA, 1501));      // 1001ms after the previous: starts over
        assertFalse(ritual.bounce(player, bedA, 1800));
        assertTrue(ritual.bounce(player, bedA, 2100));
    }

    @Test
    void anotherBedMakesTheNextBounceTheFirstAgain() {
        ritual.bounce(player, bedA, 0);
        ritual.bounce(player, bedA, 300);

        assertFalse(ritual.bounce(player, bedB, 600));
        assertFalse(ritual.bounce(player, bedB, 900));
        assertTrue(ritual.bounce(player, bedB, 1200));
    }

    @Test
    void resetDropsTheSequence() {
        ritual.bounce(player, bedA, 0);
        ritual.bounce(player, bedA, 300);

        ritual.reset(player);

        assertFalse(ritual.bounce(player, bedA, 600));
    }

    @Test
    void aCompletedRitualIsUsedUp() {
        ritual.bounce(player, bedA, 0);
        ritual.bounce(player, bedA, 300);
        assertTrue(ritual.bounce(player, bedA, 600));

        assertFalse(ritual.bounce(player, bedA, 900), "the next bounce is the first of a new sequence");
    }

    @Test
    void playersAreCountedSeparately() {
        UUID other = UUID.randomUUID();
        ritual.bounce(player, bedA, 0);
        ritual.bounce(other, bedA, 100);
        ritual.bounce(player, bedA, 200);

        assertTrue(ritual.bounce(player, bedA, 300));
        assertFalse(ritual.bounce(other, bedA, 400));
    }
}
