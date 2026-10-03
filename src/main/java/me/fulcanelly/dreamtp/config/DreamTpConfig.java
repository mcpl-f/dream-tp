package me.fulcanelly.dreamtp.config;

import org.bukkit.Particle;
import org.bukkit.Sound;

import java.util.List;
import java.util.Set;

/**
 * Typed, validated view of config.yml. Components receive only the section they need
 * (e.g. {@link HopSettings}); nothing outside {@link ConfigLoader} reads raw YAML.
 */
public record DreamTpConfig(
        String defaultLocale,
        EligibilitySettings eligibility,
        BedBouncesSettings bedBounces,
        PointSelectionSettings pointSelection,
        FinishSettings finish,
        NewcomerSettings newcomer,
        TeleportSettings teleport,
        ScheduleSettings schedule,
        InteractionSettings interaction) {

    /** The ways a player gets a dream; any listed one is enough. {@code maxPlaytimeHours} belongs to {@code PLAYTIME}. */
    public record EligibilitySettings(Set<Mode> modes, double maxPlaytimeHours) {
        public enum Mode { FIRST_JOIN, PLAYTIME, PLAYTIME_WAVES, BED_BOUNCES_ENTRY }
    }

    /** The bed-bounce ritual: {@code count} bounces on one bed, each at most {@code maxGapMillis} after the previous. */
    public record BedBouncesSettings(boolean enabled, int count, long maxGapMillis) {}

    public record PointSelectionSettings(Mode mode) {
        public enum Mode { FINITE, CYCLIC }
    }

    public record FinishSettings(Mode mode, double maxPlaytimeHours, ExitMode exitMode) {
        public enum Mode { POINTS_EXHAUSTED, PLAYTIME }

        public enum ExitMode { RETURN_ORIGIN, STAY }
    }

    /** Empty {@code waves} means newcomer waves are off and the single-dream settings above apply. */
    public record NewcomerSettings(List<Wave> waves) {
        public record Wave(long atPlaytimeSeconds, int visits) {}
    }

    public record TeleportSettings(Mode mode, HopSettings hop, EffectsSettings effects) {
        public enum Mode { DIRECT, HOP }
    }

    public record HopSettings(int count, double radius, long delayMillis) {}

    public record EffectsSettings(Particle particle, Sound sound) {}

    public record ScheduleSettings(
            int firstDelaySeconds, int intervalSeconds, int countdownSeconds, CountdownDisplay countdownDisplay) {

        public enum CountdownDisplay { CHAT, TITLE }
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
