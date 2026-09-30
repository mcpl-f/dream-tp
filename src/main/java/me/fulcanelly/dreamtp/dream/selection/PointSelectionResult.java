package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

/** Either the next {@code POINT(point)} or {@code EXHAUSTED}, which is the natural finite completion signal. */
public record PointSelectionResult(ShowcasePoint point) {

    private static final PointSelectionResult EXHAUSTED = new PointSelectionResult(null);

    public static PointSelectionResult point(ShowcasePoint point) {
        return new PointSelectionResult(point);
    }

    public static PointSelectionResult exhausted() {
        return EXHAUSTED;
    }

    public boolean isExhausted() {
        return point == null;
    }
}
