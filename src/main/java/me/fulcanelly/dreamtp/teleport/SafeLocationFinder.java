package me.fulcanelly.dreamtp.teleport;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;

/**
 * Finds a temporary landing spot near a target for intermediate hops: within a horizontal
 * radius, with free feet and head space, solid non-liquid support and no lava/fire/void.
 * Conservative on purpose: water is not accepted, and neither are unusual supports.
 * The final admin-registered point is trusted and never goes through here.
 */
public final class SafeLocationFinder {

    private static final int ATTEMPTS = 16;
    private static final int MAX_VERTICAL_SEARCH = 8;

    private static final Set<Material> LIQUIDS = Set.of(Material.WATER, Material.LAVA, Material.BUBBLE_COLUMN);
    private static final Set<Material> HAZARDS = Set.of(
            Material.FIRE, Material.SOUL_FIRE, Material.MAGMA_BLOCK, Material.CACTUS,
            Material.SWEET_BERRY_BUSH, Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.COBWEB);

    private final Random random;

    public SafeLocationFinder() {
        this(new Random());
    }

    public SafeLocationFinder(Random random) {
        this.random = random;
    }

    /** A random safe spot within {@code radius} blocks (horizontally) of the target, or empty if none found. */
    public Optional<Location> findNear(Location target, double radius) {
        World world = target.getWorld();
        if (world == null) {
            return Optional.empty();
        }

        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            double distance = radius * Math.sqrt(random.nextDouble());
            double angle = random.nextDouble() * 2 * Math.PI;
            int blockX = (int) Math.floor(target.getX() + distance * Math.cos(angle));
            int blockZ = (int) Math.floor(target.getZ() + distance * Math.sin(angle));

            // Centre of the block may sit slightly further out than the sampled point.
            double dx = blockX + 0.5 - target.getX();
            double dz = blockZ + 0.5 - target.getZ();
            if (Math.sqrt(dx * dx + dz * dz) > radius) {
                continue;
            }

            OptionalInt feetY = findStandingY(world, blockX, target.getBlockY(), blockZ);
            if (feetY.isPresent()) {
                return Optional.of(new Location(
                        world, blockX + 0.5, feetY.getAsInt(), blockZ + 0.5, target.getYaw(), target.getPitch()));
            }
        }
        return Optional.empty();
    }

    /** Whether a player fits at feet/head above the support without touching liquid or hazards. */
    public static boolean isSafeStanding(Material support, Material feet, Material head) {
        return isSafeSupport(support) && isFreeSpace(feet) && isFreeSpace(head);
    }

    private static boolean isSafeSupport(Material material) {
        return material.isSolid() && !LIQUIDS.contains(material) && !HAZARDS.contains(material);
    }

    private static boolean isFreeSpace(Material material) {
        return !material.isSolid() && !LIQUIDS.contains(material) && !HAZARDS.contains(material);
    }

    // Nearest to the target's own height first, so a spot inside/next to the build beats its roof.
    private OptionalInt findStandingY(World world, int x, int targetY, int z) {
        for (int offset = 0; offset <= MAX_VERTICAL_SEARCH; offset++) {
            for (int sign : offset == 0 ? new int[] {1} : new int[] {1, -1}) {
                int feetY = targetY + sign * offset;
                if (feetY < 1 || feetY + 1 >= world.getMaxHeight()) {
                    continue;
                }
                if (isSafeStanding(
                        world.getBlockAt(x, feetY - 1, z).getType(),
                        world.getBlockAt(x, feetY, z).getType(),
                        world.getBlockAt(x, feetY + 1, z).getType())) {
                    return OptionalInt.of(feetY);
                }
            }
        }
        return OptionalInt.empty();
    }
}
