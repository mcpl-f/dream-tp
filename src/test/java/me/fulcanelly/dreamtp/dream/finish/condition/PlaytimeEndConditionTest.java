package me.fulcanelly.dreamtp.dream.finish.condition;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;

class PlaytimeEndConditionTest {

    private static final long TWO_HOURS_IN_TICKS = 2L * 60 * 60 * 20;

    private final DreamEndCondition condition = new PlaytimeEndCondition(2.0);

    private DreamContext contextWithPlaytime(long ticks) {
        Player player = mock(Player.class);
        when(player.getStatistic(Statistic.PLAY_ONE_MINUTE)).thenReturn((int) ticks);
        return new DreamContext(player, mock(DreamSession.class));
    }

    @Test
    void doesNotEndJustBelowTheThreshold() {
        assertFalse(condition.shouldEnd(contextWithPlaytime(TWO_HOURS_IN_TICKS - 1)));
    }

    @Test
    void endsAtAndAboveTheThreshold() {
        assertTrue(condition.shouldEnd(contextWithPlaytime(TWO_HOURS_IN_TICKS)));
        assertTrue(condition.shouldEnd(contextWithPlaytime(TWO_HOURS_IN_TICKS + 1)));
    }
}
