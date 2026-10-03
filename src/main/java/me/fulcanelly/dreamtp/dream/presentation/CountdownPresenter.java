package me.fulcanelly.dreamtp.dream.presentation;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings.CountdownDisplay;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;

import org.bukkit.entity.Player;

/** Renders "N seconds left" for a countdown; ticking it down is {@code DreamSchedule}'s job. */
@RequiredArgsConstructor
public final class CountdownPresenter {

    private static final int TITLE_FADE_IN_TICKS = 0;
    private static final int TITLE_STAY_TICKS = 25;
    private static final int TITLE_FADE_OUT_TICKS = 5;

    private final DreamMessageService messages;
    private final CountdownDisplay display;

    /** The title stays as is; the chat line (also the fallback) carries the visit counter. */
    public void show(Player player, long secondsRemaining, VisitProgress progress) {
        String text = messages.countdown(player, secondsRemaining);
        if (display == CountdownDisplay.TITLE) {
            player.sendTitle(text, "", TITLE_FADE_IN_TICKS, TITLE_STAY_TICKS, TITLE_FADE_OUT_TICKS);
        }
        // Chat is also the fallback for clients/players that hide titles.
        player.sendMessage(progress.prefixed(text));
    }
}
