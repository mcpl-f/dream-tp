package me.fulcanelly.dreamtp.dream.selection;

/** Picks the next point for a player; chosen once from {@code point-selection.mode}. */
public interface PointSelectionStrategy {

    PointSelectionResult select(PointSelectionContext context);
}
