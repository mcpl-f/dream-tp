package me.fulcanelly.dreamtp.dream.finish.condition;

import me.fulcanelly.dreamtp.dream.model.DreamContext;

import org.bukkit.Statistic;

/** Ends the dream once the player's total playtime reaches the configured threshold. */
public final class PlaytimeEndCondition implements DreamEndCondition {

    private static final long TICKS_PER_HOUR = 20L * 60L * 60L;

    private final long maxTicks;

    public PlaytimeEndCondition(double maxPlaytimeHours) {
        this.maxTicks = Math.round(maxPlaytimeHours * TICKS_PER_HOUR);
    }

    @Override
    public boolean shouldEnd(DreamContext context) {
        return context.player().getStatistic(Statistic.PLAY_ONE_MINUTE) >= maxTicks;
    }
}
