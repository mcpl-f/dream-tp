package me.fulcanelly.dreamtp.dream.eligibility;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The voluntary way in: {@code count} quick bounces on the same bed. The sequence starts over when a bounce
 * comes later than {@code maxGapMillis} after the previous one or on another bed, and {@link #reset} (the player
 * landed elsewhere) drops it. Server thread only.
 *
 * <pre>
 * bounce on A -> bounce on A -> bounce on A -> true (enter the dream)
 * bounce on A -> ...too long... -> bounce on A    -> counts as the first again
 * bounce on A -> bounce on B                      -> counts as the first again
 * </pre>
 */
public final class BedBounceRitual {

    /** A bed by its foot block, so landing on either half is the same bed. */
    public record Bed(String world, int x, int y, int z) {}

    private record Progress(Bed bed, int bounces, long lastBounceMillis) {}

    private final int count;
    private final long maxGapMillis;
    private final Map<UUID, Progress> progress = new HashMap<>();

    public BedBounceRitual(int count, long maxGapMillis) {
        this.count = count;
        this.maxGapMillis = maxGapMillis;
    }

    /** Records a bounce; true when it completes the ritual (the sequence is then used up). */
    public boolean bounce(UUID playerId, Bed bed, long nowMillis) {
        Progress previous = progress.get(playerId);
        boolean continues = previous != null
                && previous.bed().equals(bed)
                && nowMillis - previous.lastBounceMillis() <= maxGapMillis;
        int bounces = continues ? previous.bounces() + 1 : 1;

        if (bounces >= count) {
            progress.remove(playerId);
            return true;
        }
        progress.put(playerId, new Progress(bed, bounces, nowMillis));
        return false;
    }

    /** The player left the bed (or the dream began, or they quit): the sequence starts over. */
    public void reset(UUID playerId) {
        progress.remove(playerId);
    }
}
