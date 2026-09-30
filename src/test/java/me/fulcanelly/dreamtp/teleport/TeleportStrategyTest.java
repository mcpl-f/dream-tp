package me.fulcanelly.dreamtp.teleport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;

class TeleportStrategyTest {

    private static final double RADIUS = 14.0;

    private final World world = mock(World.class);
    private final Location target = new Location(world, 10.25, 70.0, -5.75, 181.5f, -7.25f);

    private final Player player = mock(Player.class);
    private final TeleportEffects effects = mock(TeleportEffects.class);
    private final SafeLocationFinder finder = mock(SafeLocationFinder.class);
    private final BukkitTask pendingTask = mock(BukkitTask.class);

    /** Tasks scheduled via runTaskLater, run by hand so a test controls time. */
    private final List<Runnable> scheduled = new ArrayList<>();
    private final List<TeleportOutcome> outcomes = new ArrayList<>();
    private final List<Location> teleports = new ArrayList<>();

    private Plugin plugin;

    @BeforeEach
    void setUp() {
        plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
            scheduled.add(invocation.getArgument(1));
            return pendingTask;
        });

        when(player.isOnline()).thenReturn(true);
        when(player.teleport(any(Location.class))).thenAnswer(invocation -> {
            teleports.add(invocation.getArgument(0));
            return true;
        });
        when(finder.findNear(any(Location.class), eq(RADIUS))).thenAnswer(invocation -> {
            // Distinct spot per call, always inside the radius of the same target.
            return Optional.of(new Location(world, 10.5 + teleports.size(), 70, -5.5, 0f, 0f));
        });
    }

    private HopTeleportStrategy hop(int count) {
        return new HopTeleportStrategy(plugin, new HopSettings(count, RADIUS, 350), effects, finder);
    }

    private void runScheduledUntilIdle() {
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
        }
    }

    @Test
    void hopTeleportsCountIntermediatePositionsThenTheExactTarget() {
        hop(3).teleport(player, target, outcomes::add);
        runScheduledUntilIdle();

        assertEquals(4, teleports.size());
        assertEquals(List.of(TeleportOutcome.ARRIVED), outcomes);
    }

    @Test
    void hopFinalDestinationIsTheExactTargetIncludingFacing() {
        hop(2).teleport(player, target, outcomes::add);
        runScheduledUntilIdle();

        Location last = teleports.get(teleports.size() - 1);
        assertSame(target, last);
        assertEquals(181.5f, last.getYaw());
        assertEquals(-7.25f, last.getPitch());
    }

    @Test
    void everyIntermediateDestinationIsSearchedAroundTheSameTarget() {
        hop(3).teleport(player, target, outcomes::add);
        runScheduledUntilIdle();

        ArgumentCaptor<Location> searched = ArgumentCaptor.forClass(Location.class);
        verify(finder, times(3)).findNear(searched.capture(), eq(RADIUS));
        assertTrue(searched.getAllValues().stream().allMatch(location -> location == target));
    }

    @Test
    void hopStartsImmediatelyAndPacesLaterStepsByTheConfiguredDelay() {
        hop(2).teleport(player, target, outcomes::add);

        assertEquals(1, teleports.size());
        assertEquals(1, scheduled.size());
        verify(plugin.getServer().getScheduler()).runTaskLater(eq(plugin), any(Runnable.class), eq(7L));
    }

    @Test
    void skippedIntermediateSearchStillReachesTheFinalTarget() {
        when(finder.findNear(any(Location.class), eq(RADIUS))).thenReturn(Optional.empty());

        hop(3).teleport(player, target, outcomes::add);
        runScheduledUntilIdle();

        assertEquals(List.of(target), teleports);
        assertEquals(List.of(TeleportOutcome.ARRIVED), outcomes);
    }

    @Test
    void effectsPlayAtEveryLandingThatSucceeded() {
        hop(2).teleport(player, target, outcomes::add);
        runScheduledUntilIdle();

        verify(effects, times(3)).play(any(Location.class));
        verify(effects).play(target);
    }

    @Test
    void cancelledSequencePerformsNoLaterHopsAndReportsNothing() {
        TeleportSequence sequence = hop(3).teleport(player, target, outcomes::add);
        assertEquals(1, teleports.size());

        sequence.cancel();
        runScheduledUntilIdle();

        assertEquals(1, teleports.size());
        assertTrue(outcomes.isEmpty());
        assertFalse(sequence.isActive());
        verify(pendingTask).cancel();
    }

    @Test
    void refusedIntermediateTeleportFailsWithoutEffectsOrFurtherSteps() {
        when(player.teleport(any(Location.class))).thenReturn(false);

        hop(3).teleport(player, target, outcomes::add);
        runScheduledUntilIdle();

        assertEquals(List.of(TeleportOutcome.FAILED), outcomes);
        verify(effects, never()).play(any(Location.class));
        verify(player, times(1)).teleport(any(Location.class));
    }

    @Test
    void refusedFinalTeleportIsNotAnArrival() {
        when(player.teleport(target)).thenReturn(false);

        hop(1).teleport(player, target, outcomes::add);
        runScheduledUntilIdle();

        assertEquals(List.of(TeleportOutcome.FAILED), outcomes);
        verify(effects, never()).play(target);
    }

    @Test
    void playerGoingOfflineMidSequenceFailsIt() {
        hop(3).teleport(player, target, outcomes::add);
        when(player.isOnline()).thenReturn(false);
        runScheduledUntilIdle();

        assertEquals(1, teleports.size());
        assertEquals(List.of(TeleportOutcome.FAILED), outcomes);
    }

    @Test
    void directTeleportsOnceToTheExactTargetThenPlaysEffects() {
        TeleportSequence sequence = new DirectTeleportStrategy(effects).teleport(player, target, outcomes::add);

        assertEquals(List.of(target), teleports);
        assertEquals(List.of(TeleportOutcome.ARRIVED), outcomes);
        verify(effects).play(target);
        assertFalse(sequence.isActive());
    }

    @Test
    void directFailureIsNotAnArrivalAndPlaysNoEffects() {
        when(player.teleport(target)).thenReturn(false);

        new DirectTeleportStrategy(effects).teleport(player, target, outcomes::add);

        assertEquals(List.of(TeleportOutcome.FAILED), outcomes);
        verify(effects, never()).play(any(Location.class));
    }

    @Test
    void directOfflinePlayerFailsWithoutTeleporting() {
        when(player.isOnline()).thenReturn(false);

        new DirectTeleportStrategy(effects).teleport(player, target, outcomes::add);

        assertEquals(List.of(TeleportOutcome.FAILED), outcomes);
        verify(player, never()).teleport(any(Location.class));
    }
}
