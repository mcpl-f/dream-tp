package me.fulcanelly.dreamtp.services.eligibility;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig;

import org.bukkit.Statistic;
import org.bukkit.entity.Player;

/**
 * Only players below the configured total playtime
 * are dream-teleport candidates. */
@RequiredArgsConstructor
public final class PlayerEligibilityService {

    private static final long TICKS_PER_HOUR = 20L * 60L * 60L;

    private final DreamTpConfig config;

    public boolean isEligible(Player player) {
        long maxTicks = Math.round(config.maxPlaytimeHours() * TICKS_PER_HOUR);
        return player.getStatistic(Statistic.PLAY_ONE_MINUTE) < maxTicks;
    }
}
