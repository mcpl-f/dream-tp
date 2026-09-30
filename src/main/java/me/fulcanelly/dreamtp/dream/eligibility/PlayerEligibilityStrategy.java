package me.fulcanelly.dreamtp.dream.eligibility;

import org.bukkit.entity.Player;

/**
 * Decides who gets DreamTP. Chosen once in the bootstrap from {@code eligibility.mode}; it says
 * nothing about when a dream ends (that is point exhaustion / end conditions).
 */
public interface PlayerEligibilityStrategy {

    boolean isEligible(Player player);
}
