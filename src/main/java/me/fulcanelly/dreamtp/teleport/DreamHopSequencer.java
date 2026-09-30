package me.fulcanelly.dreamtp.teleport;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EffectsSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;

import org.bukkit.Location;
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
    private final HopSettings hop;
    private final EffectsSettings effects;
    private final SafeLocationFinder safeLocationFinder;

    public void teleport(Player player, Location target) {
        scheduleHop(player, target, hop.count());
    }

    private void scheduleHop(Player player, Location target, int hopsRemaining) {
        if (hopsRemaining <= 0 || !player.isOnline()) {
            return;
        }

        safeLocationFinder.findNear(target, hop.radius())
                .ifPresent(destination -> {
                    player.teleport(destination);
                    spawnHopEffects(destination);
                });

        long delayTicks = Math.max(1L, hop.delayMillis() / MILLIS_PER_TICK);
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
        world.spawnParticle(effects.particle(), location, 20);
        world.playSound(location, effects.sound(), 1f, 1f);
    }
}
