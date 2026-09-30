package me.fulcanelly.dreamtp.teleport;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;

/**
 * Teleports a player through {@code teleport.hop.count} temporary safe positions around the
 * target ({@code hop.delay-millis} apart), each with effects, and then to the exact target.
 * Intermediate hops are never other registered points; if no safe position is found for one,
 * it is skipped rather than teleporting somewhere unsafe.
 */
@RequiredArgsConstructor
public final class HopTeleportStrategy implements TeleportStrategy {

    private static final long MILLIS_PER_TICK = 50L;

    private final Plugin plugin;
    private final HopSettings hop;
    private final TeleportEffects effects;
    private final SafeLocationFinder safeLocationFinder;

    @Override
    public TeleportSequence teleport(Player player, Location target, Consumer<TeleportOutcome> onFinished) {
        TeleportSequence sequence = new TeleportSequence();
        step(sequence, player, target, 0, onFinished);
        return sequence;
    }

    // Step i < count is an intermediate hop, step count is the exact target.
    private void step(
            TeleportSequence sequence, Player player, Location target, int index, Consumer<TeleportOutcome> onFinished) {
        if (sequence.isCancelled()) {
            return;
        }
        if (!player.isOnline()) {
            finish(sequence, TeleportOutcome.FAILED, onFinished);
            return;
        }

        boolean last = index >= hop.count();
        Location destination = last ? target : safeLocationFinder.findNear(target, hop.radius()).orElse(null);
        if (destination != null) {
            if (!player.teleport(destination)) {
                finish(sequence, TeleportOutcome.FAILED, onFinished);
                return;
            }
            effects.play(destination);
        }

        if (last) {
            finish(sequence, TeleportOutcome.ARRIVED, onFinished);
            return;
        }
        long delayTicks = Math.max(1L, hop.delayMillis() / MILLIS_PER_TICK);
        sequence.setPending(plugin.getServer().getScheduler().runTaskLater(
                plugin, () -> step(sequence, player, target, index + 1, onFinished), delayTicks));
    }

    private void finish(TeleportSequence sequence, TeleportOutcome outcome, Consumer<TeleportOutcome> onFinished) {
        sequence.finish();
        onFinished.accept(outcome);
    }
}
