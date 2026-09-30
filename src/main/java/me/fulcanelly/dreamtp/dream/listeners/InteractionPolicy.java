package me.fulcanelly.dreamtp.dream.listeners;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.InteractionSettings;

import org.bukkit.Material;

/** Which player actions count as "touching the dream" (and so trigger an immediate teleport). */
@RequiredArgsConstructor
public final class InteractionPolicy {

    private final InteractionSettings settings;

    public boolean blockBreakTriggers() {
        return settings.blockBreak();
    }

    public boolean blockPlaceTriggers() {
        return settings.blockPlace();
    }

    public boolean adventureArmSwingFallback() {
        return settings.adventureArmSwingFallback();
    }

    /** Right-click on a block: containers and generic interactions, minus the allowed doors/buttons/levers. */
    public boolean rightClickTriggers(Material clicked, boolean isContainer) {
        if (isContainer) {
            return settings.containerOpen();
        }
        return settings.blockInteract() && !isAllowed(clicked);
    }

    private boolean isAllowed(Material material) {
        String name = material.name();
        InteractionSettings.Allow allow = settings.allow();
        return (allow.doors() && (name.endsWith("_DOOR") || name.endsWith("_TRAPDOOR") || name.endsWith("_FENCE_GATE")))
                || (allow.buttons() && name.endsWith("_BUTTON"))
                || (allow.levers() && material == Material.LEVER);
    }
}
