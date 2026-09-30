package me.fulcanelly.dreamtp.dream.eligibility;

import org.bukkit.Statistic;
import org.bukkit.entity.Player;

/** Only players below the configured total playtime are dream-teleport candidates. */
public final class PlaytimeEligibilityStrategy implements PlayerEligibilityStrategy {

    private static final long TICKS_PER_HOUR = 20L * 60L * 60L;

    private final long maxTicks;

    public PlaytimeEligibilityStrategy(double maxPlaytimeHours) {
        this.maxTicks = Math.round(maxPlaytimeHours * TICKS_PER_HOUR);
    }

    @Override
    public boolean isEligible(Player player) {
        return player.getStatistic(Statistic.PLAY_ONE_MINUTE) < maxTicks;
    }
}
