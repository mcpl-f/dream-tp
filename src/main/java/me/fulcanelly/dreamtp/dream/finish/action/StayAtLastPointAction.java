package me.fulcanelly.dreamtp.dream.finish.action;

import me.fulcanelly.dreamtp.dream.model.DreamContext;

/** Leaves the player wherever the dream left them. */
public final class StayAtLastPointAction implements DreamExitAction {

    @Override
    public void finish(DreamContext context) {
        // Nothing to do: the player is already at their last point.
    }
}
