package me.fulcanelly.dreamtp.teleport;

/** How a teleport sequence ended (a cancelled sequence reports nothing). */
public enum TeleportOutcome {
    /** The player reached the exact final target. */
    ARRIVED,
    /** A teleport was refused or the player left; the player did not reach the target. */
    FAILED
}
