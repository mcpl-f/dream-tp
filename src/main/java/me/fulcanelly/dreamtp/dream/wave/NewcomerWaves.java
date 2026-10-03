package me.fulcanelly.dreamtp.dream.wave;

import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.dream.model.DreamSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The configured newcomer waves, in config order. Playtime makes a wave due, but only a completed
 * wave (stored durably by the caller) takes it out of the line: a missed wave is shown before a later one.
 *
 * <pre>
 * playtime 11m, intro done, second pending, third pending  ->  second
 * </pre>
 */
public final class NewcomerWaves {

    private static final long TICKS_PER_SECOND = 20L;

    private final List<NewcomerWave> waves;

    public NewcomerWaves(NewcomerSettings settings) {
        List<NewcomerWave> configured = new ArrayList<>();
        for (NewcomerSettings.Wave wave : settings.waves()) {
            configured.add(new NewcomerWave(configured.size(), wave.atPlaytimeSeconds() * TICKS_PER_SECOND, wave.visits()));
        }
        this.waves = List.copyOf(configured);
    }

    public boolean isEnabled() {
        return !waves.isEmpty();
    }

    /** The first not completed wave the player has played long enough for. */
    public Optional<NewcomerWave> nextDue(long playtimeTicks, Set<Integer> completed) {
        return nextPending(completed).filter(wave -> wave.atPlaytimeTicks() <= playtimeTicks);
    }

    /** The first not completed wave, due or not: what the player is waiting for. */
    public Optional<NewcomerWave> nextPending(Set<Integer> completed) {
        return waves.stream().filter(wave -> !completed.contains(wave.index())).findFirst();
    }

    /** The wave a dream belongs to; empty for a dream that is not a newcomer wave. */
    public Optional<NewcomerWave> waveOf(DreamSession session) {
        Integer index = session.getNewcomerWaveIndex();
        return index == null || index >= waves.size() ? Optional.empty() : Optional.of(waves.get(index));
    }
}
