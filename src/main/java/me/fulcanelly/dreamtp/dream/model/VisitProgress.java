package me.fulcanelly.dreamtp.dream.model;

/**
 * "Visit X of Y" of a dream that has a known visit total. Chat lines of such a dream are
 * prefixed with it; {@link #none()} (no total) leaves them untouched.
 */
public record VisitProgress(int current, int total) {

    private static final VisitProgress NONE = new VisitProgress(0, 0);

    public static VisitProgress none() {
        return NONE;
    }

    /** The visit the player is on: before the first arrival that is already visit 1; never past the total. */
    public static VisitProgress of(int visitsDone, int total) {
        return new VisitProgress(Math.min(Math.max(visitsDone, 1), total), total);
    }

    public String prefixed(String text) {
        return total <= 0 ? text : "(" + current + "/" + total + "): " + text;
    }
}
