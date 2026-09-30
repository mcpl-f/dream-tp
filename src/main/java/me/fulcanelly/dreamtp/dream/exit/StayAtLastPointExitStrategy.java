package me.fulcanelly.dreamtp.dream.exit;

import me.fulcanelly.dreamtp.dream.model.DreamContext;

/** Leaves the player wherever the dream left them. */
public final class StayAtLastPointExitStrategy implements DreamExitStrategy {

    @Override
    public void finish(DreamContext context) {
        // Nothing to do: the player is already at their last point.
    }
}
