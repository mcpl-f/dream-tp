package me.fulcanelly.dreamtp.dream.model;

import lombok.Getter;
import lombok.Setter;
import me.fulcanelly.dreamtp.teleport.TeleportSequence;

import java.util.UUID;

/**
 * One player's live dream. Held in memory by {@code DreamCoordinator} so hot paths (interaction
 * listeners, the periodic job) never need a database lookup; the repository only makes it durable.
 */
public final class DreamSession {

    /** Row id in {@code dream_sessions}: null until the first arrival made this dream durable. Visit events point to it. */
    @Getter
    @Setter
    private volatile Long id;

    @Getter
    private final UUID playerId;

    @Getter
    private final OriginalPosition original;

    /** Position in {@code newcomer.waves} of the wave this dream is; null for a dream that is not a newcomer wave. */
    @Getter
    private final Integer newcomerWaveIndex;

    /** Arrivals so far (durable, so a resumed dream keeps counting); written by the server thread only. */
    @Getter
    private volatile int visitsDone;

    public DreamSession(UUID playerId, OriginalPosition original) {
        this(playerId, original, null, 0);
    }

    public DreamSession(UUID playerId, OriginalPosition original, Integer newcomerWaveIndex, int visitsDone) {
        this.playerId = playerId;
        this.original = original;
        this.newcomerWaveIndex = newcomerWaveIndex;
        this.visitsDone = visitsDone;
    }

    public void recordArrival() {
        visitsDone++;
    }

    /** In-memory only: the point the player was just sent to, so the next pick doesn't repeat it. */
    @Getter
    @Setter
    private volatile Long lastPointId;

    /**
     * In-memory only: true until this live session has arrived anywhere - a new dream, or one just resumed after a
     * rejoin. Its first teleport is an entry (it may join a sleeping player).
     */
    @Getter
    private volatile boolean entering = true;

    public void finishEntering() {
        entering = false;
    }

    /** In-memory only: when the player last arrived at a point (0 before the first arrival). */
    @Getter
    @Setter
    private volatile long lastArrivalMillis;

    /**
     * Whether this dream has been made durable. A new dream is only persisted once its first teleport
     * really arrived, so a failed first teleport leaves nothing behind.
     */
    @Getter
    private volatile boolean committed;

    public void markCommitted() {
        committed = true;
    }

    /** The one in-flight teleport for this player, if any. */
    private TeleportSequence teleport;

    /** Cancels whatever teleport is still pending; call before starting the next one. */
    public void cancelTeleport() {
        if (teleport != null) {
            teleport.cancel();
            teleport = null;
        }
    }

    public void setTeleport(TeleportSequence teleport) {
        this.teleport = teleport;
    }
}
