package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.InteractionSettings;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * Cancels break/place/container/interact while a dream session is active and shows one of
 * the {@code on-interrupt} lines instead - the caveman doc's "it was just a dream" beat.
 *
 * TODO(open question, see open-questions.md#interrupt-vs-natural-end and
 * DreamCoordinator#endSession): only cancels + messages for now. It does not yet decide
 * whether to also immediately re-teleport the player (back, or to another point) the way
 * the design doc's punishment flow describes - that's blocked on the same open question.
 */
@RequiredArgsConstructor
public final class DreamInteractionListener implements Listener {

    private final InteractionSettings interaction;
    private final DreamCoordinator dreamSessions;
    private final DreamMessageService messages;

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        guard(event.getPlayer(), interaction.blockBreak(), event::setCancelled);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        guard(event.getPlayer(), interaction.blockPlace(), event::setCancelled);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            boolean enabled = isContainer(event) ? interaction.containerOpen() : interaction.blockInteract();
            guard(event.getPlayer(), enabled, event::setCancelled);
        }
    }

    private void guard(Player player, boolean enabled, java.util.function.Consumer<Boolean> cancel) {
        if (!enabled) {
            return;
        }
        if (!dreamSessions.isActive(player)) {
            return;
        }

        cancel.accept(true);
        player.sendMessage(messages.randomOnInterrupt(player));
    }

    private boolean isContainer(PlayerInteractEvent event) {
        // TODO: narrow to actual container blocks (chest/barrel/shulker/etc.) instead of
        // any right-clicked block with an inventory holder - a Material allow-list is
        // probably simplest; left open since it's not decided which blocks count yet.
        return event.getClickedBlock() != null
                && event.getClickedBlock().getState() instanceof org.bukkit.inventory.InventoryHolder;
    }
}
