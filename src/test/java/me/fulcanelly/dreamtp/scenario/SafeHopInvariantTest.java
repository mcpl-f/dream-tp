package me.fulcanelly.dreamtp.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Random;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import me.fulcanelly.dreamtp.support.BukkitRegistries;
import me.fulcanelly.dreamtp.support.TerrainWorld;
import me.fulcanelly.dreamtp.teleport.SafeLocationFinder;

/**
 * Invariant-style: whatever terrain the world has, a location the finder returns must be
 * safe and inside the radius - checked by an independent re-statement of the rules.
 */
@ExtendWith(BukkitRegistries.class)
class SafeHopInvariantTest {

    private static final double RADIUS = 12.0;
    private static final Material[] PALETTE = {
            Material.AIR, Material.AIR, Material.AIR, Material.STONE, Material.STONE, Material.GRASS_BLOCK,
            Material.LAVA, Material.WATER, Material.FIRE, Material.CACTUS, Material.MAGMA_BLOCK, Material.OAK_LEAVES,
            Material.SHORT_GRASS, Material.COBWEB, Material.OAK_SLAB,
    };

    private static Material noisy(long seed, int x, int y, int z) {
        long hash = seed * 31 + x * 73856093L ^ y * 19349663L ^ z * 83492791L;
        return PALETTE[(int) Math.floorMod(new Random(hash).nextInt(), PALETTE.length)];
    }

    private static boolean isLiquid(Material m) {
        return m == Material.LAVA || m == Material.WATER;
    }

    private static void assertSafe(World world, Location target, Location found) {
        int x = found.getBlockX();
        int y = found.getBlockY();
        int z = found.getBlockZ();
        Material support = world.getBlockAt(x, y - 1, z).getType();
        Material feet = world.getBlockAt(x, y, z).getType();
        Material head = world.getBlockAt(x, y + 1, z).getType();

        assertTrue(Math.hypot(found.getX() - target.getX(), found.getZ() - target.getZ()) <= RADIUS, "outside radius");
        assertTrue(support.isSolid() && support != Material.AIR, "no support (void): " + support);
        assertFalse(feet.isSolid(), "feet blocked by " + feet);
        assertFalse(head.isSolid(), "head blocked by " + head);
        for (Material m : new Material[] {support, feet, head}) {
            assertNotEquals(Material.LAVA, m, "lava");
            assertFalse(isLiquid(m), "liquid " + m);
        }
        assertEquals(target.getWorld(), found.getWorld());
    }

    @Test
    void everyLocationReturnedOnRandomTerrainSatisfiesTheSafetyRules() {
        int found = 0;
        for (long seed = 1; seed <= 150; seed++) {
            long terrainSeed = seed;
            World world = TerrainWorld.of((x, y, z) -> y < 1 ? Material.BEDROCK : noisy(terrainSeed, x, y, z));
            Location target = new Location(world, 10.5, 64, 10.5);
            var finder = new SafeLocationFinder(new Random(seed));

            for (int i = 0; i < 20; i++) {
                Optional<Location> result = finder.findNear(target, RADIUS);
                if (result.isPresent()) {
                    found++;
                    assertSafe(world, target, result.get());
                }
            }
        }
        assertTrue(found > 100, "terrain was too hostile to exercise the invariant (" + found + ")");
    }

    @Test
    void flatGroundIsValid() {
        World world = TerrainWorld.flat(63);
        Location target = new Location(world, 0.5, 64, 0.5);

        Location found = new SafeLocationFinder(new Random(1)).findNear(target, RADIUS).orElseThrow();

        assertSafe(world, target, found);
    }

    @Test
    void insufficientHeadroomIsRejected() {
        // Solid rock except a one-block gap at y=64: feet fit, a head does not.
        World world = TerrainWorld.of((x, y, z) -> y == 64 ? Material.AIR : Material.STONE);

        assertTrue(new SafeLocationFinder(new Random(1)).findNear(new Location(world, 0.5, 64, 0.5), RADIUS).isEmpty());
    }

    @Test
    void solidFeetAndHeadSpaceIsRejected() {
        World world = TerrainWorld.of((x, y, z) -> Material.STONE);

        assertTrue(new SafeLocationFinder(new Random(1)).findNear(new Location(world, 0.5, 64, 0.5), RADIUS).isEmpty());
    }

    @Test
    void lavaGroundIsRejected() {
        World world = TerrainWorld.of((x, y, z) -> y <= 63 ? Material.LAVA : Material.AIR);

        assertTrue(new SafeLocationFinder(new Random(1)).findNear(new Location(world, 0.5, 64, 0.5), RADIUS).isEmpty());
    }

    @Test
    void voidOrMissingSupportIsRejected() {
        World world = TerrainWorld.of((x, y, z) -> Material.AIR);

        assertTrue(new SafeLocationFinder(new Random(1)).findNear(new Location(world, 0.5, 64, 0.5), RADIUS).isEmpty());
    }

    @Test
    void emptyResultWhenNothingSafeExistsInTheSearchArea() {
        // Only a single safe column exists, far outside the radius.
        World world = TerrainWorld.of((x, y, z) -> {
            boolean farIsland = x > 500;
            return y <= 63 && farIsland ? Material.STONE : Material.AIR;
        });

        assertTrue(new SafeLocationFinder(new Random(1)).findNear(new Location(world, 0.5, 64, 0.5), RADIUS).isEmpty());
    }

    @Test
    void waterIsNotAValidLandingOrSupport() {
        // Policy from #4: conservative - water is rejected until an explicit decision widens it.
        assertFalse(SafeLocationFinder.isSafeStanding(Material.WATER, Material.AIR, Material.AIR));
        assertFalse(SafeLocationFinder.isSafeStanding(Material.STONE, Material.WATER, Material.AIR));
    }
}
