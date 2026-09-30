package me.fulcanelly.dreamtp.teleport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Random;
import java.util.function.Function;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.jupiter.api.Test;

class SafeLocationFinderTest {

    private static final double RADIUS = 10.0;

    private final SafeLocationFinder finder = new SafeLocationFinder(new Random(42));

    /** A world whose material at (x, y, z) comes from {@code terrain}. */
    private static World world(Function<Integer, Material> materialAtY) {
        World world = mock(World.class);
        when(world.getMaxHeight()).thenReturn(256);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(invocation -> {
                    Block block = mock(Block.class);
                    when(block.getType()).thenReturn(materialAtY.apply(invocation.getArgument(1)));
                    return block;
                });
        return world;
    }

    /** Stone up to and including y=63, air above. */
    private static World flatWorld() {
        return world(y -> y <= 63 ? Material.STONE : Material.AIR);
    }

    private static Location target(World world) {
        return new Location(world, 100.5, 64, -40.5, 135f, 20f);
    }

    private static double horizontalDistance(Location a, Location b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    @Test
    void everyReturnedLocationIsSafeAndWithinRadius() {
        World world = flatWorld();
        Location target = target(world);

        for (int i = 0; i < 200; i++) {
            Location found = finder.findNear(target, RADIUS).orElseThrow();

            assertTrue(horizontalDistance(found, target) <= RADIUS, "outside radius: " + found);
            assertTrue(SafeLocationFinder.isSafeStanding(
                    world.getBlockAt(found.getBlockX(), found.getBlockY() - 1, found.getBlockZ()).getType(),
                    world.getBlockAt(found.getBlockX(), found.getBlockY(), found.getBlockZ()).getType(),
                    world.getBlockAt(found.getBlockX(), found.getBlockY() + 1, found.getBlockZ()).getType()));
            assertEquals(64.0, found.getY());
        }
    }

    @Test
    void keepsTheTargetsFacing() {
        Location found = finder.findNear(target(flatWorld()), RADIUS).orElseThrow();

        assertEquals(135f, found.getYaw());
        assertEquals(20f, found.getPitch());
    }

    @Test
    void findsGroundBelowTheTargetsHeight() {
        World world = world(y -> y <= 60 ? Material.STONE : Material.AIR);

        Location found = finder.findNear(target(world), RADIUS).orElseThrow();

        assertEquals(61.0, found.getY());
    }

    @Test
    void emptyWhenThereIsNoGroundNearby() {
        Optional<Location> found = finder.findNear(target(world(y -> Material.AIR)), RADIUS);

        assertTrue(found.isEmpty());
    }

    @Test
    void emptyWhenTheOnlyGroundIsLava() {
        Optional<Location> found = finder.findNear(target(world(y -> y <= 63 ? Material.LAVA : Material.AIR)), RADIUS);

        assertTrue(found.isEmpty());
    }

    @Test
    void emptyWhenTheColumnIsSolidRock() {
        assertTrue(finder.findNear(target(world(y -> Material.STONE)), RADIUS).isEmpty());
    }

    @Test
    void rejectsSolidFeetOrHeadSpace() {
        assertTrue(SafeLocationFinder.isSafeStanding(Material.STONE, Material.AIR, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.STONE, Material.STONE, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.STONE, Material.AIR, Material.STONE));
    }

    @Test
    void rejectsLavaAndWaterAnywhere() {
        assertFalse(SafeLocationFinder.isSafeStanding(Material.LAVA, Material.AIR, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.WATER, Material.AIR, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.STONE, Material.LAVA, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.STONE, Material.AIR, Material.LAVA));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.STONE, Material.WATER, Material.AIR));
    }

    @Test
    void rejectsVoidOrMissingSupport() {
        assertFalse(SafeLocationFinder.isSafeStanding(Material.AIR, Material.AIR, Material.AIR));
    }

    @Test
    void rejectsFireAndOtherHazards() {
        assertFalse(SafeLocationFinder.isSafeStanding(Material.STONE, Material.FIRE, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.MAGMA_BLOCK, Material.AIR, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.CACTUS, Material.AIR, Material.AIR));
    }

    @Test
    void grassAndFlowersCountAsFreeSpace() {
        assertTrue(SafeLocationFinder.isSafeStanding(Material.GRASS_BLOCK, Material.GRASS, Material.AIR));
    }
}
