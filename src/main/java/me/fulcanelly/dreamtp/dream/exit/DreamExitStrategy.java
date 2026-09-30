package me.fulcanelly.dreamtp.dream.exit;

import me.fulcanelly.dreamtp.dream.model.DreamContext;

/** Decides where the player goes when their dream ends; chosen once from {@code exit.mode}. */
public interface DreamExitStrategy {

    void finish(DreamContext context);
}
