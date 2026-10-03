package me.fulcanelly.dreamtp.dream.listeners;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.eligibility.BedBounceRitual;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;

/*
 * bounce on bed A: the player drops onto the bed, then is thrown up again
 *
 * bounce A -> bounce A -> bounce A -> manual Dream (3 bounces, at most 1000ms apart), and a line is said
 *                                      ... or, if the player already has a Dream: they leave it
 *
 * nothing happens when:
 *   the pause between bounces is too long
 *   OR the bounces are on different beds
 *   OR the player lands on the floor in between
 *   OR the player just jumps off the bed (up only)
 */
class BedBounceListenerTest {

    private final AtomicLong clock = new AtomicLong(1_000);
    private final World world = mock(World.class);
    private final Player player = mock(Player.class);
    private final DreamCoordinator coordinator = mock(DreamCoordinator.class);
    private final DreamMessageService messages = mock(DreamMessageService.class);
    private BedBounceListener listener;

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(world.getName()).thenReturn("world");
        when(coordinator.beginManual(player)).thenReturn(true);
        when(messages.randomOnEnter(player)).thenReturn("Down. Down. Further down.");
        listener = new BedBounceListener(coordinator, new BedBounceRitual(3, 1000), messages, clock::get);
    }

    /** A bed half at block (x, 64, 0); {@code head} halves point north, so their foot half is one block south. */
    private Block bedBlock(int x, boolean head) {
        Block block = mock(Block.class);
        Bed data = mock(Bed.class);
        when(data.getPart()).thenReturn(head ? Bed.Part.HEAD : Bed.Part.FOOT);
        when(data.getFacing()).thenReturn(BlockFace.NORTH);
        when(block.getBlockData()).thenReturn(data);
        when(block.getWorld()).thenReturn(world);
        when(block.getX()).thenReturn(x);
        when(block.getY()).thenReturn(64);
        when(block.getZ()).thenReturn(head ? -1 : 0);
        return block;
    }

    private void registerBlock(Block block) {
        when(world.getBlockAt(any(Location.class))).thenAnswer(invocation -> {
            Location at = invocation.getArgument(0);
            return at.getBlockX() == block.getX() && at.getBlockY() == block.getY() ? block : floor();
        });
    }

    private Block floor() {
        Block floor = mock(Block.class);
        when(floor.getBlockData()).thenReturn(mock(BlockData.class));
        return floor;
    }

    private Location at(double x, double y) {
        return new Location(world, x, y, 0.5);
    }

    private void move(Location from, Location to) {
        listener.onMove(new PlayerMoveEvent(player, from, to));
    }

    /** The player drops onto the bed block at {@code x} and is thrown up again, then 600ms pass. */
    private void bounceOn(Block bed) {
        registerBlock(bed);
        double x = bed.getX() + 0.5;
        move(at(x, 65.4), at(x, 64.5625));      // down onto the bed top
        clock.addAndGet(50);
        move(at(x, 64.5625), at(x, 64.9));      // up again: the bounce
        clock.addAndGet(550);
    }

    private void landOnTheFloor() {
        move(at(0.5, 66.4), at(0.5, 66.0));
        clock.addAndGet(50);
        move(at(0.5, 66.0), at(0.5, 66.3));
        clock.addAndGet(550);
    }

    @Test
    void threeQuickBouncesOnOneBedStartAManualDream() {
        Block bed = bedBlock(10, false);

        bounceOn(bed);
        bounceOn(bed);
        verify(coordinator, never()).beginManual(player);
        bounceOn(bed);

        verify(coordinator).beginManual(player);
    }

    @Test
    void theNewDreamIsAnnouncedWithAnEnterLineBecauseNoCountdownSaysAnything() {
        Block bed = bedBlock(10, false);

        bounceOn(bed);
        bounceOn(bed);
        verify(player, never()).sendMessage(anyString());
        bounceOn(bed);

        verify(player).sendMessage("Down. Down. Further down.");
    }

    @Test
    void nothingIsSaidWhenTheEntryIsRefusedOrThereAreNoLines() {
        Block bed = bedBlock(10, false);
        when(coordinator.beginManual(player)).thenReturn(false);
        for (int i = 0; i < 3; i++) {
            bounceOn(bed);
        }
        when(coordinator.beginManual(player)).thenReturn(true);
        when(messages.randomOnEnter(player)).thenReturn("");
        for (int i = 0; i < 3; i++) {
            bounceOn(bed);
        }

        verify(player, never()).sendMessage(anyString());
    }

    @Test
    void bouncingOnTheHeadAndTheFootOfTheSameBedIsOneBed() {
        Block foot = bedBlock(10, false);
        Block head = bedBlock(10, true);
        when(head.getRelative(BlockFace.SOUTH)).thenReturn(foot);

        bounceOn(foot);
        bounceOn(head);
        bounceOn(foot);

        verify(coordinator).beginManual(player);
    }

    @Test
    void aTooLongPauseStartsTheCountOver() {
        Block bed = bedBlock(10, false);
        bounceOn(bed);
        bounceOn(bed);

        clock.addAndGet(5_000);
        bounceOn(bed);

        verify(coordinator, never()).beginManual(player);
    }

    @Test
    void anotherBedStartsTheCountOver() {
        Block bedA = bedBlock(10, false);
        Block bedB = bedBlock(14, false);
        bounceOn(bedA);
        bounceOn(bedA);

        bounceOn(bedB);

        verify(coordinator, never()).beginManual(player);
    }

    @Test
    void landingOnTheFloorStartsTheCountOver() {
        Block bed = bedBlock(10, false);
        bounceOn(bed);
        bounceOn(bed);

        landOnTheFloor();
        bounceOn(bed);

        verify(coordinator, never()).beginManual(player);
    }

    @Test
    void jumpingOffTheBedIsNotABounce() {
        Block bed = bedBlock(10, false);
        registerBlock(bed);

        for (int i = 0; i < 3; i++) {
            move(at(10.5, 64.5625), at(10.5, 64.9));      // up only, no drop before it
            clock.addAndGet(600);
        }

        verify(coordinator, never()).beginManual(player);
    }

    @Test
    void aDropFollowedByAnUpwardStepMuchLaterIsNotABounce() {
        Block bed = bedBlock(10, false);
        registerBlock(bed);

        for (int i = 0; i < 3; i++) {
            move(at(10.5, 65.4), at(10.5, 64.5625));      // landed without bouncing (sneaking)
            clock.addAndGet(2_000);
            move(at(10.5, 64.5625), at(10.5, 64.9));      // and jumped much later
            clock.addAndGet(100);
        }

        verify(coordinator, never()).beginManual(player);
    }

    @Test
    void turningOrWalkingFlatDoesNothing() {
        Block bed = bedBlock(10, false);
        registerBlock(bed);

        move(at(10.5, 64.5625), at(10.7, 64.5625));

        verify(coordinator, never()).beginManual(player);
    }

    @Test
    void threeQuickBouncesDuringADreamLeaveItInsteadOfStartingAnother() {
        Block bed = bedBlock(10, false);
        when(coordinator.isActive(player)).thenReturn(true);

        bounceOn(bed);
        bounceOn(bed);
        verify(coordinator, never()).leave(player);
        bounceOn(bed);

        verify(coordinator).leave(player);
        verify(coordinator, never()).beginManual(player);
        verify(player, never()).sendMessage(anyString());       // the exit line comes with the exit itself
    }

    @Test
    void leavingNeedsTheSameConditionAsEntering() {
        Block bedA = bedBlock(10, false);
        Block bedB = bedBlock(14, false);
        when(coordinator.isActive(player)).thenReturn(true);

        bounceOn(bedA);
        bounceOn(bedA);
        bounceOn(bedB);                     // another bed: the count starts over
        clock.addAndGet(5_000);
        bounceOn(bedB);                     // too long a pause: again

        verify(coordinator, never()).leave(player);
    }

    @Test
    void quittingForgetsTheSequence() {
        Block bed = bedBlock(10, false);
        bounceOn(bed);
        bounceOn(bed);

        listener.onQuit(new PlayerQuitEvent(player, "left"));
        bounceOn(bed);

        verify(coordinator, never()).beginManual(player);
    }

    @Test
    void theRitualCanBeRepeatedAfterItStartedADream() {
        Block bed = bedBlock(10, false);

        for (int i = 0; i < 6; i++) {
            bounceOn(bed);
        }

        verify(coordinator, times(2)).beginManual(player);
    }
}
