package me.fulcanelly.dreamtp.dream.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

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
}
