package me.fulcanelly.dreamtp.dream.presentation;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings.CountdownDisplay;
import me.fulcanelly.dreamtp.dream.model.VisitProgress;

class CountdownPresenterTest {

    private final Player player = mock(Player.class);
    private final DreamMessageService messages = mock(DreamMessageService.class);

    CountdownPresenterTest() {
        when(messages.countdown(player, 2)).thenReturn("Something is about to happen... (2s)");
    }

    @Test
    void chatModeSendsOnlyChat() {
        new CountdownPresenter(messages, CountdownDisplay.CHAT).show(player, 2, VisitProgress.none());

        verify(player).sendMessage("Something is about to happen... (2s)");
        verify(player, never()).sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
    }

    /*
     * countdown-display: title, 2 seconds left:  title  "2"
     *                                            chat   "Something is about to happen... (2s)"
     *
     * wave dream, visit 2 of 3:                  title  "2"
     *                                            chat   "(2/3): Something is about to happen... (2s)"
     */

    @Test
    void titleModeShowsOnlyTheNumberAndKeepsTheFullTextInChat() {
        new CountdownPresenter(messages, CountdownDisplay.TITLE).show(player, 2, VisitProgress.none());

        verify(player).sendTitle(eq("2"), eq(""), anyInt(), anyInt(), anyInt());
        verify(player).sendMessage("Something is about to happen... (2s)");
    }

    @Test
    void waveDreamPrefixesTheChatLineButNotTheTitle() {
        new CountdownPresenter(messages, CountdownDisplay.TITLE).show(player, 2, new VisitProgress(2, 3));

        verify(player).sendTitle(eq("2"), eq(""), anyInt(), anyInt(), anyInt());
        verify(player).sendMessage("(2/3): Something is about to happen... (2s)");
    }
}
