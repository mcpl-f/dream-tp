package me.fulcanelly.dreamtp.services.teleport;

import org.bukkit.Location;

import java.util.Optional;

/**
 * Finds a landing spot near a target that won't drop a player into void/lava/a wall.
 *
 * TODO(open question, see open-questions.md#safe-landing): the caveman doc floats both
 * a raycast-down-from-above approach and full pathfinding. Start with the simplest
 * version that ships: scan straight down from a high Y at (x, z) for the first two
 * stacked solid blocks with air above, cap the number of columns tried per hop, and
 * skip the hop (or fall back to the exact target) if nothing safe is found nearby.
 */
public final class SafeLocationFinder {

    public Optional<Location> findNear(Location target, double radius) {
        throw new UnsupportedOperationException("not implemented yet - see class javadoc");
    }
}
