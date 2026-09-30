package me.fulcanelly.dreamtp.services.teleport;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Teleports a player to {@code target} via {@code teleport.hops} quick jumps around it
 * ({@code hop-radius-blocks}, {@code hop-delay-millis} apart), each with a particle/sound,
 * instead of one flat jump - see plan.md's "Example teleport flow".
 */
@RequiredArgsConstructor
public final class DreamHopSequencer {

    private static final long MILLIS_PER_TICK = 50L;

    private final Plugin plugin;
    private final DreamTpConfig config;
    private final SafeLocationFinder safeLocationFinder;

    public void teleport(Player player, Location target) {
        scheduleHop(player, target, config.hops());
    }

    private void scheduleHop(Player player, Location target, int hopsRemaining) {
        if (hopsRemaining <= 0 || !player.isOnline()) {
            return;
        }

        safeLocationFinder.findNear(target, config.hopRadiusBlocks())
                .ifPresent(destination -> {
                    player.teleport(destination);
                    spawnHopEffects(destination);
                });

        long delayTicks = Math.max(1L, config.hopDelayMillis() / MILLIS_PER_TICK);
        plugin.getServer().getScheduler().runTaskLater(
                plugin,
                () -> scheduleHop(player, target, hopsRemaining - 1),
                delayTicks);
    }

    private void spawnHopEffects(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        // TODO(open question): invalid particle/sound names in config.yml fail silently
        // here. Boundary-guard validates its config up front (ConfigValidator) instead of
        // at use time - worth doing the same once this settles.
        try {
            world.spawnParticle(Particle.valueOf(config.hopParticle()), location, 20);
            world.playSound(location, Sound.valueOf(config.hopSound()), 1f, 1f);
        } catch (IllegalArgumentException ignored) {
        }
    }
}
