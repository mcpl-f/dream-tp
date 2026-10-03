package me.fulcanelly.dreamtp.dream.selection;

/** Picks the next point for a player; chosen once from {@code point-selection}. */
public interface PointSelectionStrategy {

    PointSelectionResult select(PointSelectionContext context);

    /** How many of the dream's latest visits {@link #select} looks at (see {@link PointSelectionContext#recentPointIds()}). */
    default int recentPointsNeeded() {
        return 0;
    }
}
