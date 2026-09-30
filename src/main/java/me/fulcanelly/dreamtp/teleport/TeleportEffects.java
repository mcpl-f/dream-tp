package me.fulcanelly.dreamtp.teleport;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EffectsSettings;

import org.bukkit.Location;
import org.bukkit.World;

/** Particle + sound at a spot the player has just reached; only call it after a teleport succeeded. */
@RequiredArgsConstructor
public final class TeleportEffects {

    private final EffectsSettings settings;

    public void play(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        world.spawnParticle(settings.particle(), location, 20);
        world.playSound(location, settings.sound(), 1f, 1f);
    }
}
