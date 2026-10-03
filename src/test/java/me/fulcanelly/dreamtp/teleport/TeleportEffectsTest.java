package me.fulcanelly.dreamtp.teleport;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Random;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import me.fulcanelly.dreamtp.config.DreamTpConfig.EffectsSettings;
import me.fulcanelly.dreamtp.support.BukkitRegistries;

/*
 * landing -> one particle and one sound, each picked at random from its configured list
 *    -> one entry in a list: always that one
 *    -> several: every one of them gets played in time, and nothing outside the list
 */
@ExtendWith(BukkitRegistries.class)
class TeleportEffectsTest {

    private final World world = mock(World.class);
    private final Location landing = new Location(world, 1, 64, 1);

    @Test
    void aSingleEntryIsAlwaysPlayed() {
        var effects = new TeleportEffects(
                new EffectsSettings(List.of(Particle.PORTAL), List.of(Sound.ENTITY_ENDERMAN_TELEPORT)), new Random(1));

        for (int i = 0; i < 5; i++) {
            effects.play(landing);
        }

        verify(world, times(5)).spawnParticle(Particle.PORTAL, landing, 20);
        verify(world, times(5)).playSound(landing, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
    }

    @Test
    void everyListedEffectComesUpAndNothingElse() {
        var particles = List.of(Particle.SMOKE, Particle.SOUL_FIRE_FLAME, Particle.REVERSE_PORTAL);
        var sounds = List.of(Sound.BLOCK_END_GATEWAY_SPAWN, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE);
        var effects = new TeleportEffects(new EffectsSettings(particles, sounds), new Random(7));

        for (int i = 0; i < 100; i++) {
            effects.play(landing);
        }

        for (Particle particle : particles) {
            verify(world, atLeastOnce()).spawnParticle(particle, landing, 20);
        }
        for (Sound sound : sounds) {
            verify(world, atLeastOnce()).playSound(landing, sound, 1f, 1f);
        }
        verify(world, times(100)).spawnParticle(any(Particle.class), eq(landing), anyInt());
        verify(world, times(100)).playSound(eq(landing), any(Sound.class), anyFloat(), anyFloat());
    }

    @Test
    void aLocationWithoutAWorldPlaysNothing() {
        var effects = new TeleportEffects(
                new EffectsSettings(List.of(Particle.PORTAL), List.of(Sound.ENTITY_ENDERMAN_TELEPORT)));

        effects.play(new Location(null, 0, 0, 0));
    }
}
