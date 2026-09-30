package me.fulcanelly.dreamtp.config;

import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EndSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ExitSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.HopSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.ScheduleSettings;

import java.util.ArrayList;
import java.util.List;

/** Range/consistency checks on an already-typed config; every problem names its YAML path. */
public final class ConfigValidator {

    public List<String> validate(DreamTpConfig config) {
        List<String> problems = new ArrayList<>();

        EligibilitySettings eligibility = config.eligibility();
        if (eligibility.mode() == EligibilitySettings.Mode.PLAYTIME) {
            positive(problems, "eligibility.max-playtime-hours", eligibility.maxPlaytimeHours());
        }

        EndSettings end = config.end();
        if (end.mode() == EndSettings.Mode.PLAYTIME) {
            positive(problems, "end.max-playtime-hours", end.maxPlaytimeHours());
        }

        ExitSettings exit = config.exit();
        if (!(exit.returnChance() >= 0.0 && exit.returnChance() <= 1.0)) {
            problems.add("exit.return-chance: must be between 0 and 1 (got " + exit.returnChance() + ")");
        }

        HopSettings hop = config.teleport().hop();
        atLeast(problems, "teleport.hop.count", hop.count(), 1);
        atLeast(problems, "teleport.hop.radius", hop.radius(), 0);
        atLeast(problems, "teleport.hop.delay-millis", hop.delayMillis(), 0);

        ScheduleSettings schedule = config.schedule();
        atLeast(problems, "schedule.first-delay-seconds", schedule.firstDelaySeconds(), 0);
        atLeast(problems, "schedule.interval-seconds", schedule.intervalSeconds(), 1);
        atLeast(problems, "schedule.countdown-seconds", schedule.countdownSeconds(), 0);

        return problems;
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
