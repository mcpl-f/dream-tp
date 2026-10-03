package me.fulcanelly.dreamtp.dream.finish.condition;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWave;
import me.fulcanelly.dreamtp.dream.wave.NewcomerWaves;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.IntSupplier;

/**
 * Ends a dream once the player has arrived at its number of points: a newcomer wave has its own, any other
 * dream the global {@code max-visits} of {@code finish.mode} (none if that is not configured). It also says how many
 * visits a dream is shown to have ("(2/5)").
 */
@RequiredArgsConstructor
public final class VisitLimitEndCondition implements DreamEndCondition {

    private final NewcomerWaves waves;
    /** The global limit for dreams that are not waves; 0 = none. */
    private final int globalMaxVisits;
    /** With finite selection a dream cannot have more visits than there are points, so the shown global total is capped by them. */
    private final boolean cappedByPoints;

    @Override
    public boolean shouldEnd(DreamContext context) {
        DreamSession session = context.session();
        OptionalInt limit = limitOf(session);
        return limit.isPresent() && session.getVisitsDone() >= limit.getAsInt();
    }

    public OptionalInt limitOf(DreamSession session) {
        Optional<NewcomerWave> wave = waves.waveOf(session);
        if (wave.isPresent()) {
            return OptionalInt.of(wave.get().visits());
        }
        return globalMaxVisits > 0 ? OptionalInt.of(globalMaxVisits) : OptionalInt.empty();
    }

    /** The total in "(visit/total)": the limit; the global one is capped by the registered points with finite selection. */
    public OptionalInt totalOf(DreamSession session, IntSupplier registeredPoints) {
        OptionalInt limit = limitOf(session);
        if (limit.isEmpty() || !cappedByPoints || waves.waveOf(session).isPresent()) {
            return limit;
        }
        return OptionalInt.of(Math.min(limit.getAsInt(), registeredPoints.getAsInt()));
    }
}
