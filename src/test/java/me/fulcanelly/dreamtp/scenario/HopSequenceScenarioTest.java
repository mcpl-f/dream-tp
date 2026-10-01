package me.fulcanelly.dreamtp.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;
import me.fulcanelly.dreamtp.support.BukkitRegistries;
import me.fulcanelly.dreamtp.support.FakeScheduler;
import me.fulcanelly.dreamtp.support.TerrainWorld;
import me.fulcanelly.dreamtp.teleport.HopTeleportStrategy;
import me.fulcanelly.dreamtp.teleport.SafeLocationFinder;
import me.fulcanelly.dreamtp.teleport.TeleportEffects;
import me.fulcanelly.dreamtp.teleport.TeleportOutcome;

/** The real hop strategy on the real safe-location finder, paced by virtual time. */
@ExtendWith(BukkitRegistries.class)
class HopSequenceScenarioTest {

    private static final double RADIUS = 14.0;
    private static final int HOPS = 3;

    private final FakeScheduler clock = new FakeScheduler();
    private final Player player = mock(Player.class);
    private final List<Location> teleports = new ArrayList<>();
    private final List<TeleportOutcome> outcomes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(player.isOnline()).thenReturn(true);
        when(player.teleport(any(Location.class))).thenAnswer(invocation -> {
            teleports.add(invocation.getArgument(0));
            return true;
        });
    }

    private HopTeleportStrategy strategy() {
        return new HopTeleportStrategy(
                clock.plugin(),
                new HopSettings(HOPS, RADIUS, 350),
                mock(TeleportEffects.class),
                new SafeLocationFinder(new Random(5)));
    }

    @Test
    void safeRandomHopsAroundTheTargetThenTheExactPointIncludingFacing() {
        World world = TerrainWorld.flat(63);
        Location target = new Location(world, 250.5, 64, -120.25, 211.5f, -9.75f);
        // Other registered points exist elsewhere; hops must never be "other points".
        List<Location> otherPoints = List.of(new Location(world, 1000.5, 64, 1000.5), new Location(world, -500.5, 64, 0.5));

        strategy().teleport(player, target, outcomes::add);
        clock.advance(10 * 20);

        assertEquals(HOPS + 1, teleports.size());
        for (Location hop : teleports.subList(0, HOPS)) {
            assertTrue(Math.hypot(hop.getX() - target.getX(), hop.getZ() - target.getZ()) <= RADIUS, "outside radius");
            assertEquals(64.0, hop.getY());
            assertNotEquals(target, hop);
            otherPoints.forEach(other -> assertNotEquals(other, hop));
        }
        Location last = teleports.get(HOPS);
        assertSame(target, last);
        assertEquals(211.5f, last.getYaw());
        assertEquals(-9.75f, last.getPitch());
        assertEquals(List.of(TeleportOutcome.ARRIVED), outcomes);
    }

    @Test
    void hopsArePacedByTheConfiguredDelay() {
        World world = TerrainWorld.flat(63);

        strategy().teleport(player, new Location(world, 0.5, 64, 0.5), outcomes::add);
        assertEquals(1, teleports.size());

        clock.advance(6);   // 350 ms = 7 ticks, not yet
        assertEquals(1, teleports.size());
        clock.advance(1);
        assertEquals(2, teleports.size());
    }

    @Test
    void withNoSafeSpotAnywhereTheSequenceStillEndsExactlyAtTheTarget() {
        World world = TerrainWorld.of((x, y, z) -> Material.AIR);
        Location target = new Location(world, 5.5, 64, 5.5, 10f, 20f);

        strategy().teleport(player, target, outcomes::add);
        clock.advance(10 * 20);

        assertEquals(List.of(target), teleports);
        assertEquals(List.of(TeleportOutcome.ARRIVED), outcomes);
    }
}
