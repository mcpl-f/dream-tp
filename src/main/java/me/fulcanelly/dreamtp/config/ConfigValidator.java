package me.fulcanelly.dreamtp.config;

import me.fulcanelly.dreamtp.config.DreamTpConfig.BedBouncesSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.FinishSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;

import java.util.ArrayList;
import java.util.List;

/** Range/consistency checks on an already-typed config; every problem names its YAML path. */
public final class ConfigValidator {

    public List<String> validate(DreamTpConfig config) {
        List<String> problems = new ArrayList<>();

        EligibilitySettings eligibility = config.eligibility();
        if (eligibility.modes().contains(EligibilitySettings.Mode.PLAYTIME)) {
            positive(problems, "eligibility.max-playtime-hours", eligibility.maxPlaytimeHours());
        }
        if (eligibility.modes().contains(EligibilitySettings.Mode.PLAYTIME_WAVES)
                && config.newcomer().waves().isEmpty()) {
            problems.add("eligibility.mode: playtime-waves needs at least one wave in newcomer.waves");
        }

        BedBouncesSettings bounces = config.bedBounces();
        atLeast(problems, "bed-bounces.count", bounces.count(), 1);
        atLeast(problems, "bed-bounces.max-gap-millis", bounces.maxGapMillis(), 1);

        atLeast(problems, "point-selection.ensure-last-points-uniq", config.pointSelection().ensureLastPointsUniq(), 0);

        FinishSettings finish = config.finish();
        if (finish.modes().contains(FinishSettings.Mode.PLAYTIME)) {
            positive(problems, "finish.max-playtime-hours", finish.maxPlaytimeHours());
        }
        if (finish.modes().contains(FinishSettings.Mode.MAX_VISITS)) {
            atLeast(problems, "finish.mode[max-visits]", finish.maxVisits(), 1);
        }

        newcomerWaves(problems, config.newcomer());

        HopSettings hop = config.teleport().hop();
        atLeast(problems, "teleport.hop.count", hop.count(), 1);
        atLeast(problems, "teleport.hop.radius", hop.radius(), 0);
        atLeast(problems, "teleport.hop.delay-millis", hop.delayMillis(), 0);

        ScheduleSettings schedule = config.schedule();
        atLeast(problems, "schedule.first-enter-delay-seconds", schedule.firstEnterDelaySeconds(), 0);
        atLeast(problems, "schedule.next-point-interval-seconds", schedule.nextPointIntervalSeconds(), 1);
        atLeast(problems, "schedule.countdown-seconds", schedule.countdownSeconds(), 0);

        SharedDreamsSettings shared = config.sharedDreams();
        atLeast(problems, "shared-dreams.recent-point-window", shared.recentPointWindow(), 1);
        if (shared.onTriggerTp() == SharedDreamsSettings.TransitionShare.INDEPENDENT) {
            problems.add("shared-dreams.on-trigger-tp: must be one or all (got independent); turn sharing off with shared-dreams.enabled: false");
        }

        return problems;
    }

    // Waves are picked in list order, so a later wave must not become due before an earlier one.
    private void newcomerWaves(List<String> problems, NewcomerSettings newcomer) {
        long previousAt = 0;
        for (int i = 0; i < newcomer.waves().size(); i++) {
            NewcomerSettings.Wave wave = newcomer.waves().get(i);
            String path = "newcomer.waves[" + i + "]";
            atLeast(problems, path + ".visits", wave.visits(), 1);
            if (wave.atPlaytimeSeconds() < previousAt) {
                problems.add(path + ".at-playtime: must not be earlier than the previous wave");
            }
            previousAt = wave.atPlaytimeSeconds();
        }
    }

    private void positive(List<String> problems, String path, double value) {
        if (!(value > 0.0)) {
            problems.add(path + ": must be greater than 0 (got " + value + ")");
        }
    }

    // NaN fails the comparison too, so it is rejected along with out-of-range values.
    private void atLeast(List<String> problems, String path, double value, double min) {
        if (!(value >= min)) {
            problems.add(path + ": must be at least " + format(min) + " (got " + format(value) + ")");
        }
    }

    private String format(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }
}
