package me.fulcanelly.dreamtp.dream.presentation;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.MessageCatalog;

import org.bukkit.entity.Player;

import java.util.List;
import java.util.Random;

@RequiredArgsConstructor
public final class DreamMessageService {

    private final MessageCatalog messages;
    private final Random random = new Random();

    public String countdown(Player player, long secondsRemaining) {
        return messages.message(locale(player), "countdown")
                .replace("{seconds}", Long.toString(secondsRemaining));
    }

    /** One of the configured "it was just a dream"-style lines, picked at random. */
    public String randomOnInterrupt(Player player) {
        return randomLine(player, "on-interrupt");
    }

    /** One of the lines for falling asleep on their own (no countdown says anything then), at random; "" if none. */
    public String randomOnEnter(Player player) {
        return randomLine(player, "on-enter");
    }

    /** One of the lines for a dream ending, at random; "" if none. */
    public String randomOnExit(Player player) {
        return randomLine(player, "on-exit");
    }

    private String randomLine(Player player, String key) {
        List<String> lines = messages.messageList(locale(player), key);
        if (lines.isEmpty()) {
            return "";
        }
        return lines.get(random.nextInt(lines.size()));
    }

    private String locale(Player player) {
        // TODO: Player#getLocale() once on a Bukkit API version that exposes client
        // locale reliably (1.16's Player#getLocale() is deprecated/unreliable pre-1.12
        // clients); default-locale is the safe fallback until that's confirmed fine here.
        return messages.defaultLocale();
    }
}
