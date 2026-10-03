package me.fulcanelly.dreamtp.dream.finish.action;

import me.fulcanelly.dreamtp.dream.model.DreamContext;

/** Decides where the player goes when their dream ends; chosen once from {@code finish.exit-mode}. */
public interface DreamExitAction {

    void finish(DreamContext context);
}
