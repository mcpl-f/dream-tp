package me.fulcanelly.dreamtp.dream.end;

import me.fulcanelly.dreamtp.dream.model.DreamContext;

/**
 * A reason to end a dream that is independent of point selection (e.g. playtime). Running out of
 * points is not one of these: selection reports that itself as {@code EXHAUSTED}.
 */
public interface DreamEndCondition {

    boolean shouldEnd(DreamContext context);
}
