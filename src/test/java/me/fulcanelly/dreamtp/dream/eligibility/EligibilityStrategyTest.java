package me.fulcanelly.dreamtp.dream.eligibility;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class EligibilityStrategyTest {

    private static final long TWO_HOURS_IN_TICKS = 2L * 60 * 60 * 20;

    private final PlayerEligibilityStrategy firstJoin = new FirstJoinEligibilityStrategy();
    private final PlayerEligibilityStrategy twoHourPlaytime = new PlaytimeEligibilityStrategy(2.0);

    private static Player playerWithPlaytime(long ticks) {
        Player player = mock(Player.class);
        when(player.getStatistic(Statistic.PLAY_ONE_MINUTE)).thenReturn((int) ticks);
        return player;
    }

    @Test
    void firstJoinPlayerIsEligible() {
        Player newcomer = mock(Player.class);
        when(newcomer.hasPlayedBefore()).thenReturn(false);

        assertTrue(firstJoin.isEligible(newcomer));
    }

    @Test
    void returningPlayerIsNotEligibleInFirstJoinMode() {
        Player returning = mock(Player.class);
        when(returning.hasPlayedBefore()).thenReturn(true);

        assertFalse(firstJoin.isEligible(returning));
    }

    @Test
    void playtimeJustBelowThresholdIsEligible() {
        assertTrue(twoHourPlaytime.isEligible(playerWithPlaytime(TWO_HOURS_IN_TICKS - 1)));
    }

    @Test
    void playtimeAtThresholdIsNotEligible() {
        assertFalse(twoHourPlaytime.isEligible(playerWithPlaytime(TWO_HOURS_IN_TICKS)));
    }

    @Test
    void playtimeAboveThresholdIsNotEligible() {
        assertFalse(twoHourPlaytime.isEligible(playerWithPlaytime(TWO_HOURS_IN_TICKS + 1)));
    }

    @Test
    void fractionalHourThresholdIsHonoured() {
        PlayerEligibilityStrategy halfHour = new PlaytimeEligibilityStrategy(0.5);

        assertTrue(halfHour.isEligible(playerWithPlaytime(30 * 60 * 20 - 1)));
        assertFalse(halfHour.isEligible(playerWithPlaytime(30 * 60 * 20)));
    }
}
