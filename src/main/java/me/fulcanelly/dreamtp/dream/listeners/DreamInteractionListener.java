package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;

import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Cancels break/place/container/block-interact while a dream is active, shows an {@code on-interrupt}
 * line and asks the coordinator to move the player to the next point immediately. Adapter only: which
 * interactions count is {@link InteractionPolicy}'s call, and several events from one action are
 * collapsed into one transition by the coordinator/schedule.
 */
@RequiredArgsConstructor
public final class DreamInteractionListener implements Listener {

    private final Plugin plugin;
    private final InteractionPolicy policy;
    private final DreamCoordinator coordinator;
    private final DreamMessageService messages;

    // Players with a PlayerInteractEvent this tick, so an arm swing that belongs to it is not a second trigger.
    private final Set<UUID> interactedThisTick = new HashSet<>();

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (policy.blockBreakTriggers()) {
            trigger(event.getPlayer(), event::setCancelled);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (policy.blockPlaceTriggers()) {
            trigger(event.getPlayer(), event::setCancelled);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (policy.adventureArmSwingFallback()) {
            markInteracted(event.getPlayer());
        }
        // Main hand only: Bukkit fires the same right-click again for the off hand.
        if (event.isCancelled() || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null) {
            return;
        }

        Block clicked = event.getClickedBlock();
        if (policy.rightClickTriggers(clicked.getType(), isContainer(clicked))) {
            trigger(event.getPlayer(), event::setCancelled);
        }
    }

    /**
     * Optional, off by default: Adventure mode cancels breaking before any block event fires, so a
     * swing with no interact event this tick is treated as a break attempt.
     */
    @EventHandler(ignoreCancelled = true)
    public void onArmSwing(PlayerAnimationEvent event) {
        Player player = event.getPlayer();
        if (!policy.adventureArmSwingFallback()
                || event.getAnimationType() != PlayerAnimationType.ARM_SWING
                || player.getGameMode() != GameMode.ADVENTURE
                || !coordinator.isActive(player)) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!interactedThisTick.contains(player.getUniqueId())) {
                interrupt(player);
            }
        }, 1L);
    }

    private void trigger(Player player, Consumer<Boolean> cancel) {
        if (!coordinator.isActive(player)) {
            return;
        }
        cancel.accept(true);
        interrupt(player);
    }

    private void interrupt(Player player) {
        if (coordinator.interrupt(player)) {
            player.sendMessage(coordinator.progress(player).prefixed(messages.randomOnInterrupt(player)));
        }
    }

    private void markInteracted(Player player) {
        if (interactedThisTick.add(player.getUniqueId())) {
            plugin.getServer().getScheduler().runTaskLater(
                    plugin, () -> interactedThisTick.remove(player.getUniqueId()), 2L);
        }
    }

    // TODO: narrow to actual container blocks (chest/barrel/shulker/etc.) instead of any block
    // with an inventory holder - a Material allow-list is probably simplest.
    private boolean isContainer(Block block) {
        return block.getState() instanceof InventoryHolder;
    }
}
