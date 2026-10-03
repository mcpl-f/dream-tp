package me.fulcanelly.dreamtp.teleport;

import me.fulcanelly.dreamtp.config.DreamTpConfig.EffectsSettings;

import org.bukkit.Location;
import org.bukkit.World;

import java.util.List;
import java.util.Random;

/**
 * Particle + sound at a spot the player has just reached, each picked at random from the configured lists;
 * only call it after a teleport succeeded.
 */
public final class TeleportEffects {

    private final EffectsSettings settings;
    private final Random random;

    public TeleportEffects(EffectsSettings settings) {
        this(settings, new Random());
    }

    public TeleportEffects(EffectsSettings settings, Random random) {
        this.settings = settings;
        this.random = random;
    }

    public void play(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        world.spawnParticle(pick(settings.particles()), location, 20);
        world.playSound(location, pick(settings.sounds()), 1f, 1f);
    }

    private <T> T pick(List<T> options) {
        return options.get(random.nextInt(options.size()));
    }
}
