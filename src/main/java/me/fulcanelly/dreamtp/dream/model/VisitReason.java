package me.fulcanelly.dreamtp.dream.model;

/**
 * What triggered a visit. Stored with every visit event (lower-case) for debugging only; nothing reads it back
 * to make a decision.
 */
public enum VisitReason {

    /** First visit of a dream that is a newcomer wave. */
    PLANNED_WAVE,
    /** First visit of a dream the player started themselves by bouncing on a bed. */
    MANUAL_ENTRY_BED,
    /** First visit of a dream an admin started for the player with {@code /dream start}. */
    MANUAL_ENTRY_ADMIN,
    /** First visit of a dream started on join because the player is eligible (first-join / playtime). */
    JOIN_ELIGIBILITY,
    /** The regular timer ran out. */
    TIMER,
    /** A protected interaction sent the player on. */
    INTERACTION,
    /** Entering a dream: the player joined a sleeping player. */
    SHARED_DREAM_JOIN,
    /** A transition with {@code one}: the player joined another sleeping player. */
    SHARED_DREAM_MEET,
    /** A transition with {@code all}: everyone but the target moved to a sleeping player. */
    SHARED_DREAM_GATHER,
    /** A transition with {@code all}: moved together with the triggerer to the one point they freshly selected. */
    SHARED_DREAM_ALL
    // TODO refer exact config option, not just it's enum value fucking idion + add this to claude.md etc
}
