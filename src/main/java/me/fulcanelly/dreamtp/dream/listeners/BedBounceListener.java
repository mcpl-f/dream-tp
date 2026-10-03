package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.eligibility.BedBounceRitual;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Turns movement into bed bounces for {@link BedBounceRitual}; a completed ritual starts a manual dream, or, for a
 * player who is already in a dream, leaves it.
 * Bukkit has no bounce event, so a bounce is read from the movement itself: a downward step followed at once
 * by an upward one, with the player's feet at the top of a bed.
 *
 * <pre>
 * falling onto a bed    -> down, up (feet on the bed)     -> bounce
 * landing on the floor  -> down, up (feet on the floor)   -> the sequence is dropped
 * jumping off a bed     -> up only                        -> nothing
 * </pre>
 *
 * Runs on every movement packet, so it does nothing but compare Y until a down-then-up flip happens.
 */
@RequiredArgsConstructor
public final class BedBounceListener implements Listener {

    // Down and up steps of one bounce are a tick or two apart; later than this the "down" is stale.
    private static final long LANDING_WINDOW_MILLIS = 250;
    private static final double BED_TOP = 9.0 / 16.0;
    private static final double BED_TOP_TOLERANCE = 0.1;

    private final DreamCoordinator coordinator;
    private final BedBounceRitual ritual;
    private final DreamMessageService messages;
    private final LongSupplier clockMillis;

    private final Map<UUID, Long> lastDownStepMillis = new HashMap<>();

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();

        double dy = to == null ? 0 : to.getY() - from.getY();

        if (dy == 0) {
            return;
        }

        Player player = event.getPlayer();

        long now = clockMillis.getAsLong();

        if (dy < 0) {
            lastDownStepMillis.put(player.getUniqueId(), now);
            return;
        }

        Long downAt = lastDownStepMillis.remove(player.getUniqueId());

        if (downAt == null || now - downAt > LANDING_WINDOW_MILLIS) {
            return;
        }

        landed(player, from, now);
    }

    private void landed(Player player, Location feet, long now) {
        UUID playerId = player.getUniqueId();
        BedBounceRitual.Bed bed = bedUnder(feet);

        if (bed == null) {
            ritual.reset(playerId);
            return;
        }

        if (ritual.bounce(playerId, bed, now)) {
            if (coordinator.isActive(player)) {
                coordinator.leave(player);
            } else if (coordinator.beginManual(player)) {
                sayOnEnter(player);
            }
        }
    }

    // The dream starts at once, with no countdown line before it, so this is the only thing that tells the player.
    private void sayOnEnter(Player player) {
        String line = messages.randomOnEnter(player);
        if (!line.isEmpty()) {
            player.sendMessage(line);
        }
    }

    // Standing on a bed puts the feet at its top (9/16 of the block), still inside the bed's block.
    private BedBounceRitual.Bed bedUnder(Location feet) {
        Block block = feet.getBlock();
        BlockData data = block.getBlockData();

        if (!(data instanceof Bed bed) || Math.abs(feet.getY() - feet.getBlockY() - BED_TOP) > BED_TOP_TOLERANCE) {
            return null;
        }
        
        Block foot = bed.getPart() == Bed.Part.HEAD ? block.getRelative(bed.getFacing().getOppositeFace()) : block;
        return new BedBounceRitual.Bed(foot.getWorld().getName(), foot.getX(), foot.getY(), foot.getZ());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastDownStepMillis.remove(event.getPlayer().getUniqueId());
        ritual.reset(event.getPlayer().getUniqueId());
    }
}
