package me.fulcanelly.dreamtp.teleport;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/** How a player physically gets to a showcase point; chosen once from {@code teleport.mode}. */
public interface TeleportStrategy {

    /**
     * Starts moving {@code player} to the exact {@code target}. {@code onFinished} is called once,
     * after the final teleport succeeded or the sequence failed - never after {@link TeleportSequence#cancel()}.
     * It may run before this method returns.
     */
    TeleportSequence teleport(Player player, Location target, Consumer<TeleportOutcome> onFinished);
}
