package me.fulcanelly.dreamtp.dream.eligibility;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;

import org.bukkit.Statistic;
import org.bukkit.entity.Player;

/**
 * Only players below the configured total playtime
 * are dream-teleport candidates. */
@RequiredArgsConstructor
public final class PlayerEligibilityService {

    private static final long TICKS_PER_HOUR = 20L * 60L * 60L;

    private final EligibilitySettings settings;

    public boolean isEligible(Player player) {
        long maxTicks = Math.round(settings.maxPlaytimeHours() * TICKS_PER_HOUR);
        return player.getStatistic(Statistic.PLAY_ONE_MINUTE) < maxTicks;
    }
}
