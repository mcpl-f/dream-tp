package me.fulcanelly.dreamtp.teleport;

import lombok.RequiredArgsConstructor;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/** One jump straight to the exact target. */
@RequiredArgsConstructor
public final class DirectTeleportStrategy implements TeleportStrategy {

    private final TeleportEffects effects;

    @Override
    public TeleportSequence teleport(Player player, Location target, Consumer<TeleportOutcome> onFinished) {
        TeleportSequence sequence = new TeleportSequence();
        boolean arrived = player.isOnline() && player.teleport(target);
        if (arrived) {
            effects.play(target);
        }
        sequence.finish();
        onFinished.accept(arrived ? TeleportOutcome.ARRIVED : TeleportOutcome.FAILED);
        return sequence;
    }
}
