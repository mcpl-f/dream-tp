package me.fulcanelly.dreamtp.dream.finish.condition;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;

/** Ends a newcomer wave once the player has arrived at its configured number of points. */
@RequiredArgsConstructor
public final class VisitLimitEndCondition implements DreamEndCondition {

    private final NewcomerWaves waves;

    @Override
    public boolean shouldEnd(DreamContext context) {
        DreamSession session = context.session();
        return waves.waveOf(session).map(wave -> session.getVisitsDone() >= wave.visits()).orElse(false);
    }
}
