package me.fulcanelly.dreamtp.dream.finish.action;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;

/*
 * dream ends -> the wrapped exit action runs (e.g. back to where they were) -> then the player is told an on-exit line
 */
class ExitMessageActionTest {

    private final Player player = mock(Player.class);
    private final DreamExitAction wrapped = mock(DreamExitAction.class);
    private final DreamMessageService messages = mock(DreamMessageService.class);
    private final DreamContext context = new DreamContext(
            player, new DreamSession(UUID.randomUUID(), new OriginalPosition("world", 0, 64, 0, 0f, 0f)));

    @Test
    void theLineComesAfterTheWrappedExit() {
        when(messages.randomOnExit(player)).thenReturn("Wake up. No. Don't turn around.");

        new ExitMessageAction(wrapped, messages).finish(context);

        InOrder order = inOrder(wrapped, player);
        order.verify(wrapped).finish(context);
        order.verify(player).sendMessage("Wake up. No. Don't turn around.");
    }

    @Test
    void withoutAnyLinesOnlyTheWrappedExitRuns() {
        when(messages.randomOnExit(player)).thenReturn("");

        new ExitMessageAction(wrapped, messages).finish(context);

        verify(wrapped).finish(context);
        verify(player, never()).sendMessage(anyString());
    }
}
