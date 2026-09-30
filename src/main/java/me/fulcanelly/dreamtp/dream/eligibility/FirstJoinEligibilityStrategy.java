package me.fulcanelly.dreamtp.dream.eligibility;

import org.bukkit.entity.Player;

/** Only players joining the server for the very first time are dream-teleport candidates. */
public final class FirstJoinEligibilityStrategy implements PlayerEligibilityStrategy {

    @Override
    public boolean isEligible(Player player) {
        return !player.hasPlayedBefore();
    }
}
