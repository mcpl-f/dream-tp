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
        InteractionSettings interaction,
        SharedDreamsSettings sharedDreams) {

    /** The ways a player gets a dream; any listed one is enough. {@code maxPlaytimeHours} belongs to {@code PLAYTIME}. */
    public record EligibilitySettings(Set<Mode> modes, double maxPlaytimeHours) {
        public enum Mode { FIRST_JOIN, PLAYTIME, PLAYTIME_WAVES, BED_BOUNCES_ENTRY }
    }

    /** The bed-bounce ritual: {@code count} bounces on one bed, each at most {@code maxGapMillis} after the previous. */
    public record BedBouncesSettings(boolean enabled, int count, long maxGapMillis) {}

    /**
     * {@code randomOrder}: random points, or registration order. {@code ensureLastPointsUniq}: with cyclic selection in
     * random order, the next point is none of the dream's last N visits (0 = no limit).
     */
    public record PointSelectionSettings(Mode mode, boolean randomOrder, int ensureLastPointsUniq) {
        public enum Mode { FINITE, CYCLIC }
    }

    /**
     * What ends a dream: any listed mode does. {@code maxPlaytimeHours} belongs to {@code PLAYTIME}, {@code maxVisits}
     * to {@code MAX_VISITS} (0 when that is not listed); running out of points always ends it.
     */
    public record FinishSettings(Set<Mode> modes, double maxPlaytimeHours, int maxVisits, ExitMode exitMode) {
        public enum Mode { POINTS_EXHAUSTED, PLAYTIME, MAX_VISITS }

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

    /** What is played at a landing: one particle and one sound, each picked at random from its (non-empty) list. */
    public record EffectsSettings(List<Particle> particles, List<Sound> sounds) {}

    public record ScheduleSettings(
            int firstEnterDelaySeconds, int nextPointIntervalSeconds, int countdownSeconds, CountdownDisplay countdownDisplay) {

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

    /**
     * How players who are in a dream right now affect each other; every player keeps their own dream.
     * {@code onTriggerTp} is for interaction-triggered transitions, {@code onTimerTp} for timer ones.
     */
    public record SharedDreamsSettings(
            boolean enabled,
            TpMode tpMode,
            JoinTarget joinTarget,
            TransitionShare onTriggerTp,
            TransitionShare onTimerTp,
            AllPointSelection allPointSelection,
            int recentPointWindow) {

        /** Where a player is sent to meet another sleeper: their exact spot, or the point they were last at. */
        public enum TpMode { TO_PLAYER, TO_POINT }

        /** Which sleeper is tried first when several are available. */
        public enum JoinTarget { RANDOM, MOST_RECENT }

        /**
         * INDEPENDENT: only the player's own plain transition; ONE: only they move, joining another sleeper if one fits;
         * ALL: everyone moves. INDEPENDENT is not valid for {@code on-trigger-tp} (sharing off is {@code enabled: false}).
         */
        public enum TransitionShare { INDEPENDENT, ONE, ALL }

        /** Whose point history picks the fresh point of an ALL transition. */
        public enum AllPointSelection { TRIGGERER, EVERYONE }

        public static SharedDreamsSettings disabled() {
            return new SharedDreamsSettings(
                    false, TpMode.TO_PLAYER, JoinTarget.RANDOM,
                    TransitionShare.ONE, TransitionShare.INDEPENDENT, AllPointSelection.TRIGGERER, 3);
        }
    }
}
