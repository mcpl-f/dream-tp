package me.fulcanelly.dreamtp.dream.finish.action;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.presentation.DreamMessageService;

import org.bukkit.entity.Player;

/** Runs the wrapped exit action, then says a random on-exit line to the player. */
@RequiredArgsConstructor
public final class ExitMessageAction implements DreamExitAction {

    private final DreamExitAction exit;
    private final DreamMessageService messages;

    @Override
    public void finish(DreamContext context) {
        exit.finish(context);

        Player player = context.player();
        String line = messages.randomOnExit(player);
        if (!line.isEmpty()) {
            player.sendMessage(line);
        }
    }
}
