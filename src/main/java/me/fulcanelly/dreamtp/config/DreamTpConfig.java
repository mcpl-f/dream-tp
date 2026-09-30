package me.fulcanelly.dreamtp.config;

import org.bukkit.Particle;
import org.bukkit.Sound;

/**
 * Typed, validated view of config.yml. Components receive only the section they need
 * (e.g. {@link HopSettings}); nothing outside {@link ConfigLoader} reads raw YAML.
 */
public record DreamTpConfig(
        String defaultLocale,
        EligibilitySettings eligibility,
        PointSelectionSettings pointSelection,
        EndSettings end,
        ExitSettings exit,
        TeleportSettings teleport,
        ScheduleSettings schedule,
        InteractionSettings interaction) {

    public record EligibilitySettings(Mode mode, double maxPlaytimeHours) {
        public enum Mode { FIRST_JOIN, PLAYTIME }
    }

    public record PointSelectionSettings(Mode mode) {
        public enum Mode { FINITE, CYCLIC }
    }

    public record EndSettings(Mode mode, double maxPlaytimeHours) {
        public enum Mode { POINTS_EXHAUSTED, PLAYTIME }
    }

    /** {@code returnChance} only matters for {@link Mode#RETURN_ORIGIN}. */
    public record ExitSettings(Mode mode, double returnChance) {
        public enum Mode { RETURN_ORIGIN, STAY }
    }

    public record TeleportSettings(Mode mode, HopSettings hop, EffectsSettings effects) {
        public enum Mode { DIRECT, HOP }
    }

    public record HopSettings(int count, double radius, long delayMillis) {}

    public record EffectsSettings(Particle particle, Sound sound) {}

    public record ScheduleSettings(
            int firstDelaySeconds, int intervalSeconds, int countdownSeconds, CountdownDisplay countdownDisplay) {

        private static final long TICKS_PER_SECOND = 20L;

        public enum CountdownDisplay { CHAT, TITLE }

        public long intervalTicks() {
            return intervalSeconds * TICKS_PER_SECOND;
        }
    }

    public record InteractionSettings(
            boolean blockBreak,
            boolean blockPlace,
            boolean containerOpen,
            boolean blockInteract,
            Allow allow,
            boolean adventureArmSwingFallback) {

        public record Allow(boolean doors, boolean buttons, boolean levers) {}
    }
}
