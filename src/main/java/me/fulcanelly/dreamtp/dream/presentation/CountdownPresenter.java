package me.fulcanelly.dreamtp.dream.presentation;

import lombok.RequiredArgsConstructor;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Sends a once-a-second "dream starts in N" message, then runs a callback when it hits zero. */
@RequiredArgsConstructor
public final class CountdownPresenter {

    private static final long TICKS_PER_SECOND = 20L;

    private final Plugin plugin;
    private final DreamMessageService messages;

    public void start(Player player, long seconds, Runnable onFinished) {
        tick(player, seconds, onFinished);
    }

    private void tick(Player player, long secondsRemaining, Runnable onFinished) {
        if (!player.isOnline()) {
            return;
        }
        if (secondsRemaining <= 0) {
            onFinished.run();
            return;
        }

        player.sendMessage(messages.countdown(player, secondsRemaining));
        plugin.getServer().getScheduler().runTaskLater(
                plugin, () -> tick(player, secondsRemaining - 1, onFinished), TICKS_PER_SECOND);
    }
}
