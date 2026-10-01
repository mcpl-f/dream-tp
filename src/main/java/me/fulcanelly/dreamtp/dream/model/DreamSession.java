package me.fulcanelly.dreamtp.dream.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import me.fulcanelly.dreamtp.teleport.TeleportSequence;

import java.util.UUID;

/**
 * One player's live dream. Held in memory by {@code DreamCoordinator} so hot paths (interaction
 * listeners, the periodic job) never need a database lookup; the repository only makes it durable.
 */
@RequiredArgsConstructor
public final class DreamSession {

    @Getter
    private final UUID playerId;

    @Getter
    private final OriginalPosition original;

    /** In-memory only: the point the player was just sent to, so the next pick doesn't repeat it. */
    @Getter
    @Setter
    private volatile Long lastPointId;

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
