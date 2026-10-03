package me.fulcanelly.dreamtp.dream.listeners;

import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.util.Map;
import java.util.UUID;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.InteractionSettings;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;

class DreamInteractionListenerTest {

    private final Player player = mock(Player.class);
    private final DreamCoordinator coordinator = mock(DreamCoordinator.class);
    private final DreamMessageService messages = mock(DreamMessageService.class);
    private final List<Map.Entry<Long, Runnable>> scheduled = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getGameMode()).thenReturn(GameMode.ADVENTURE);
        when(coordinator.isActive(player)).thenReturn(true);
        when(coordinator.interrupt(player)).thenReturn(true);
        when(coordinator.progress(player)).thenReturn(VisitProgress.none());
        when(messages.randomOnInterrupt(player)).thenReturn("It was just a dream.");
    }

    private DreamInteractionListener listener(boolean armSwingFallback) {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
            scheduled.add(Map.entry(invocation.<Long>getArgument(2), invocation.<Runnable>getArgument(1)));
            return null;
        });
        var settings = new InteractionSettings(
                true, true, true, true, new InteractionSettings.Allow(true, true, true), armSwingFallback);
        return new DreamInteractionListener(plugin, new InteractionPolicy(settings), coordinator, messages);
    }

    private void runScheduled() {
        // Like the server: shortest delay first.
        List<Map.Entry<Long, Runnable>> tasks = new ArrayList<>(scheduled);
        scheduled.clear();
        tasks.stream().sorted(Map.Entry.comparingByKey()).forEach(task -> task.getValue().run());
    }

    private PlayerInteractEvent rightClick(Material material, boolean container, EquipmentSlot hand) {
        Block block = mock(Block.class);
        when(block.getType()).thenReturn(material);
        BlockState state = container ? mock(Chest.class) : mock(BlockState.class);
        when(block.getState()).thenReturn(state);
        return new PlayerInteractEvent(
                player, Action.RIGHT_CLICK_BLOCK, new ItemStack(Material.AIR), block, BlockFace.NORTH, hand);
    }

    @Test
    void protectedBlockBreakIsCancelledAndTriggersOnce() {
        var event = new BlockBreakEvent(mock(Block.class), player);

        listener(false).onBreak(event);

        assertTrue(event.isCancelled());
        verify(coordinator, times(1)).interrupt(player);
        verify(player, times(1)).sendMessage("It was just a dream.");
    }

    @Test
    void protectedBlockPlaceIsCancelledAndTriggersOnce() {
        var event = mock(BlockPlaceEvent.class);
        when(event.getPlayer()).thenReturn(player);

        listener(false).onPlace(event);

        verify(event).setCancelled(true);
        verify(coordinator, times(1)).interrupt(player);
    }

    @Test
    void containerOpenIsCancelledAndTriggers() {
        var event = rightClick(Material.CHEST, true, EquipmentSlot.HAND);

        listener(false).onInteract(event);

        assertTrue(event.isCancelled());
        verify(coordinator).interrupt(player);
    }

    @Test
    void genericBlockInteractionIsCancelledAndTriggers() {
        var event = rightClick(Material.CRAFTING_TABLE, false, EquipmentSlot.HAND);

        listener(false).onInteract(event);

        assertTrue(event.isCancelled());
        verify(coordinator).interrupt(player);
    }

    @Test
    void doorsButtonsAndLeversAreLeftAlone() {
        for (Material material : new Material[] {Material.OAK_DOOR, Material.STONE_BUTTON, Material.LEVER}) {
            var event = rightClick(material, false, EquipmentSlot.HAND);

            listener(false).onInteract(event);

            assertFalse(event.isCancelled(), material + " must pass through");
        }
        verify(coordinator, never()).interrupt(player);
    }

    @Test
    void offHandRepeatOfTheSameClickIsIgnored() {
        var event = rightClick(Material.CRAFTING_TABLE, false, EquipmentSlot.OFF_HAND);

        listener(false).onInteract(event);

        verify(coordinator, never()).interrupt(player);
    }

    @Test
    void playersWithoutADreamAreNotTouched() {
        when(coordinator.isActive(player)).thenReturn(false);
        var event = new BlockBreakEvent(mock(Block.class), player);

        listener(false).onBreak(event);

        assertFalse(event.isCancelled());
        verify(coordinator, never()).interrupt(player);
    }

    @Test
    void secondEventOfTheSameActionStillCancelsButSendsNoSecondLine() {
        when(coordinator.interrupt(player)).thenReturn(true, false);
        var breakEvent = new BlockBreakEvent(mock(Block.class), player);
        var clickEvent = rightClick(Material.CRAFTING_TABLE, false, EquipmentSlot.HAND);
        DreamInteractionListener listener = listener(false);

        listener.onBreak(breakEvent);
        listener.onInteract(clickEvent);

        assertTrue(breakEvent.isCancelled());
        assertTrue(clickEvent.isCancelled());
        verify(player, times(1)).sendMessage("It was just a dream.");
    }

    @Test
    void armSwingDoesNothingWhileTheFallbackIsOff() {
        DreamInteractionListener listener = listener(false);

        listener.onArmSwing(new PlayerAnimationEvent(player));
        runScheduled();

        verify(coordinator, never()).interrupt(player);
    }

    @Test
    void armSwingAloneTriggersOnceInAdventureMode() {
        DreamInteractionListener listener = listener(true);

        listener.onArmSwing(new PlayerAnimationEvent(player));
        runScheduled();

        verify(coordinator, times(1)).interrupt(player);
    }

    @Test
    void armSwingIsIgnoredOutsideAdventureMode() {
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        DreamInteractionListener listener = listener(true);

        listener.onArmSwing(new PlayerAnimationEvent(player));
        runScheduled();

        verify(coordinator, never()).interrupt(player);
    }

    @Test
    void armSwingBelongingToAnInteractionDoesNotTriggerASecondTime() {
        DreamInteractionListener listener = listener(true);

        listener.onArmSwing(new PlayerAnimationEvent(player));
        listener.onInteract(rightClick(Material.CRAFTING_TABLE, false, EquipmentSlot.HAND));
        runScheduled();

        verify(coordinator, times(1)).interrupt(player);
    }

    @Test
    void armSwingOfAnAllowedDoorClickDoesNotTrigger() {
        DreamInteractionListener listener = listener(true);

        listener.onInteract(rightClick(Material.OAK_DOOR, false, EquipmentSlot.HAND));
        listener.onArmSwing(new PlayerAnimationEvent(player));
        runScheduled();

        verify(coordinator, never()).interrupt(player);
    }
}
