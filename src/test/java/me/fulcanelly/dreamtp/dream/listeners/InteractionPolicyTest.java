package me.fulcanelly.dreamtp.dream.listeners;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.InteractionSettings;

class InteractionPolicyTest {

    private static InteractionPolicy policy(boolean containers, boolean interact, boolean doors, boolean buttons,
            boolean levers) {
        return new InteractionPolicy(new InteractionSettings(
                true, true, containers, interact, new InteractionSettings.Allow(doors, buttons, levers), false));
    }

    private final InteractionPolicy defaults = policy(true, true, true, true, true);

    @Test
    void doorsButtonsAndLeversPassThroughByDefault() {
        assertFalse(defaults.rightClickTriggers(Material.OAK_DOOR, false));
        assertFalse(defaults.rightClickTriggers(Material.IRON_DOOR, false));
        assertFalse(defaults.rightClickTriggers(Material.OAK_TRAPDOOR, false));
        assertFalse(defaults.rightClickTriggers(Material.OAK_FENCE_GATE, false));
        assertFalse(defaults.rightClickTriggers(Material.STONE_BUTTON, false));
        assertFalse(defaults.rightClickTriggers(Material.POLISHED_BLACKSTONE_BUTTON, false));
        assertFalse(defaults.rightClickTriggers(Material.LEVER, false));
    }

    @Test
    void otherBlockInteractionsTrigger() {
        assertTrue(defaults.rightClickTriggers(Material.CRAFTING_TABLE, false));
        assertTrue(defaults.rightClickTriggers(Material.NOTE_BLOCK, false));
        assertTrue(defaults.rightClickTriggers(Material.STONE, false));
    }

    @Test
    void containersTriggerWhenEnabled() {
        assertTrue(defaults.rightClickTriggers(Material.CHEST, true));
        assertFalse(policy(false, true, true, true, true).rightClickTriggers(Material.CHEST, true));
    }

    @Test
    void allowListsCanBeSwitchedOff() {
        assertTrue(policy(true, true, false, true, true).rightClickTriggers(Material.OAK_DOOR, false));
        assertTrue(policy(true, true, true, false, true).rightClickTriggers(Material.STONE_BUTTON, false));
        assertTrue(policy(true, true, true, true, false).rightClickTriggers(Material.LEVER, false));
    }

    @Test
    void genericInteractionCanBeSwitchedOff() {
        assertFalse(policy(true, false, false, false, false).rightClickTriggers(Material.CRAFTING_TABLE, false));
    }
}
