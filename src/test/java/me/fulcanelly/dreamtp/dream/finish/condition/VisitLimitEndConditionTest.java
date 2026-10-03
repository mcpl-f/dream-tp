package me.fulcanelly.dreamtp.dream.finish.condition;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;

/*
 * wave of 2 visits:  arrived 0 -> goes on
 *                    arrived 1 -> goes on
 *                    arrived 2 -> ends
 */
class VisitLimitEndConditionTest {

    private final OriginalPosition origin = new OriginalPosition("world", 0, 64, 0, 0f, 0f);
    private final VisitLimitEndCondition condition = new VisitLimitEndCondition(
            new NewcomerWaves(new NewcomerSettings(List.of(new NewcomerSettings.Wave(0, 2)))));

    private boolean endsAfter(int visitsDone) {
        DreamSession session = new DreamSession(UUID.randomUUID(), origin, 0, visitsDone);
        return condition.shouldEnd(new DreamContext(mock(Player.class), session));
    }

    @Test
    void waveEndsOnceItsVisitsAreDone() {
        assertFalse(endsAfter(0));
        assertFalse(endsAfter(1));
        assertTrue(endsAfter(2));
    }

    @Test
    void dreamThatIsNotAWaveNeverEndsByVisits() {
        DreamSession manual = new DreamSession(UUID.randomUUID(), origin, null, 50);

        assertFalse(condition.shouldEnd(new DreamContext(mock(Player.class), manual)));
    }
}
