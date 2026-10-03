package me.fulcanelly.dreamtp.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import me.fulcanelly.dreamtp.support.BukkitRegistries;
import me.fulcanelly.dreamtp.config.DreamTpConfig.BedBouncesSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.EligibilitySettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.FinishSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.NewcomerSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;

@ExtendWith(BukkitRegistries.class)
class ConfigLoaderTest {

    private static DreamTpConfig parse(String yaml) {
        try {
            YamlConfiguration root = new YamlConfiguration();
            root.loadFromString(yaml);
            return ConfigLoader.parse(root);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static String message(String yaml) {
        return assertThrows(InvalidConfigException.class, () -> parse(yaml)).getMessage();
    }

    // Only that the file a fresh install starts with loads: its values are for admins to change.
    @Test
    void shippedConfigYmlLoadsWithoutProblems() throws Exception {
        try (Reader reader = new InputStreamReader(
                getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            assertDoesNotThrow(() -> ConfigLoader.parse(YamlConfiguration.loadConfiguration(reader)));
        }
    }

    @Test
    void emptyConfigFallsBackToDefaults() {
        DreamTpConfig config = assertDoesNotThrow(() -> parse(""));

        assertEquals(3, config.teleport().hop().count());
        assertEquals(30, config.schedule().nextPointIntervalSeconds());
    }

    @Test
    void acceptsLowercaseParticleAndKebabModes() {
        DreamTpConfig config = parse("""
                finish:
                  mode: playtime
                  max-playtime-hours: 1.5
                teleport:
                  effects:
                    particle: portal
                """);

        assertEquals(Set.of(FinishSettings.Mode.PLAYTIME), config.finish().modes());
        assertEquals(List.of(Particle.PORTAL), config.teleport().effects().particles());
    }

    /*
     * teleport.effects.particle / sound: a list, one of them is played at random (a single value is a list of one)
     */

    @Test
    void effectsAreLists() {
        DreamTpConfig config = parse("""
                teleport:
                  effects:
                    particle: [portal, SMOKE, soul_fire_flame]
                    sound:
                      - ENTITY_ENDERMAN_TELEPORT
                      - item_chorus_fruit_teleport
                """);

        assertEquals(List.of(Particle.PORTAL, Particle.SMOKE, Particle.SOUL_FIRE_FLAME),
                config.teleport().effects().particles());
        assertEquals(List.of(Sound.ENTITY_ENDERMAN_TELEPORT, Sound.ITEM_CHORUS_FRUIT_TELEPORT),
                config.teleport().effects().sounds());
    }

    @Test
    void effectsDefaultToThePortalAndTheEndermanSound() {
        DreamTpConfig config = parse("");

        assertEquals(List.of(Particle.PORTAL), config.teleport().effects().particles());
        assertEquals(List.of(Sound.ENTITY_ENDERMAN_TELEPORT), config.teleport().effects().sounds());
    }

    @Test
    void anEmptyEffectListIsRejected() {
        String message = message("""
                teleport:
                  effects:
                    particle: []
                """);

        assertTrue(message.contains("teleport.effects.particle: must list at least one particle"), message);
    }

    @Test
    void everyUnknownEntryOfAnEffectListIsReported() {
        String message = message("""
                teleport:
                  effects:
                    particle: [PORTAL, SPARKLES_OF_DOOM]
                    sound: [MOO, ENTITY_ENDERMAN_TELEPORT]
                """);

        assertTrue(message.contains("teleport.effects.particle: unknown particle 'SPARKLES_OF_DOOM'"), message);
        assertTrue(message.contains("teleport.effects.sound: unknown sound 'MOO'"), message);
    }

    @ParameterizedTest
    @CsvSource({
            "teleport.hop.count,-1,at least 1",
            "teleport.hop.count,0,at least 1",
            "teleport.hop.radius,-0.5,at least 0",
            "teleport.hop.delay-millis,-1,at least 0",
            "schedule.next-point-interval-seconds,0,at least 1",
            "schedule.next-point-interval-seconds,-30,at least 1",
            "schedule.first-enter-delay-seconds,-1,at least 0",
            "schedule.countdown-seconds,-1,at least 0",
            "shared-dreams.recent-point-window,0,at least 1",
            "point-selection.ensure-last-points-uniq,-1,at least 0",
    })
    void rejectsOutOfRangeNumbers(String path, String value, String expectedProblem) {
        String message = message(nested(path, value));

        assertTrue(message.contains(path + ": must be " + expectedProblem), message);
        assertTrue(message.contains("(got " + value.replaceAll("\\.0$", "") + ")"), message);
    }

    @ParameterizedTest
    @CsvSource({
            "eligibility,mode,max-playtime-hours",
            "finish,mode,max-playtime-hours",
    })
    void playtimeModeRequiresPositiveThreshold(String section, String modeKey, String thresholdKey) {
        String message = message(section + ":\n  " + modeKey + ": playtime\n  " + thresholdKey + ": 0\n");

        assertTrue(message.contains(section + "." + thresholdKey + ": must be greater than 0 (got 0.0)"), message);
    }

    @Test
    void thresholdIsNotCheckedWhenModeDoesNotUseIt() {
        assertDoesNotThrow(() -> parse("finish:\n  mode: points-exhausted\n  max-playtime-hours: 0\n"));
    }

    @ParameterizedTest
    @CsvSource({
            "eligibility.mode,sometimes,first-join, playtime",
            "point-selection.mode,random,finite, cyclic",
            "finish.mode,never,points-exhausted, playtime",
            "finish.exit-mode,teleport,return-origin, stay",
            "teleport.mode,warp,direct, hop",
            "schedule.countdown-display,popup,chat, title",
            "shared-dreams.tp-mode,teleport,to-player, to-point",
            "shared-dreams.join-target,nearest,random, most-recent",
            "shared-dreams.on-trigger-tp,some,one,all",
            "shared-dreams.on-timer-tp,some,independent,'one, all'",
            "shared-dreams.all-point-selection,anyone,triggerer, everyone",
    })
    void rejectsUnknownModes(String path, String value, String expectedA, String expectedB) {
        String message = message(nested(path, value));

        assertTrue(message.contains(path + ": unknown value '" + value + "'"), message);
        assertTrue(message.contains(expectedA) && message.contains(expectedB.trim()), message);
    }

    @Test
    void rejectsUnknownParticleAndSound() {
        String message = message("""
                teleport:
                  effects:
                    particle: SPARKLES_OF_DOOM
                    sound: MOO
                """);

        assertTrue(message.contains("teleport.effects.particle: unknown particle 'SPARKLES_OF_DOOM'"), message);
        assertTrue(message.contains("teleport.effects.sound: unknown sound 'MOO'"), message);
    }

    @Test
    void rejectsWrongTypes() {
        String message = message("""
                teleport:
                  hop:
                    count: three
                interaction:
                  block-break: maybe
                """);

        assertTrue(message.contains("teleport.hop.count: must be a whole number (got 'three')"), message);
        assertTrue(message.contains("interaction.block-break: must be true or false (got 'maybe')"), message);
    }

    @Test
    void reportsEveryProblemAtOnce() {
        String message = message("""
                teleport:
                  hop:
                    count: -1
                schedule:
                  next-point-interval-seconds: 0
                finish:
                  exit-mode: nope
                """);

        assertTrue(message.contains("teleport.hop.count"), message);
        assertTrue(message.contains("schedule.next-point-interval-seconds"), message);
        assertTrue(message.contains("finish.exit-mode"), message);
    }

    @ParameterizedTest
    @CsvSource({
            "teleport.hop.count,1",
            "teleport.hop.radius,0",
            "teleport.hop.delay-millis,0",
            "schedule.first-enter-delay-seconds,0",
            "schedule.next-point-interval-seconds,1",
            "schedule.countdown-seconds,0",
            "shared-dreams.recent-point-window,1",
            "point-selection.ensure-last-points-uniq,0",
    })
    void acceptsTheSmallestValidValueOfEveryNumericBoundary(String path, String value) {
        assertDoesNotThrow(() -> parse(nested(path, value)));
    }

    @Test
    void everyDocumentedModeIsAccepted() {
        assertDoesNotThrow(() -> parse("""
                eligibility: { mode: first-join }
                point-selection: { mode: cyclic }
                finish: { mode: playtime, max-playtime-hours: 0.5, exit-mode: stay }
                teleport: { mode: direct }
                schedule: { countdown-display: chat }
                """));
    }

    /*
     * newcomer.waves:
     *   - at-playtime: 0m, visits: 3   -> wave 0
     *   - at-playtime: 3m, visits: 3   -> wave 1   (a wave is its position in the list)
     *   - at-playtime: 1h, visits: 5   -> wave 2
     */

    @Test
    void wavesAreReadInOrderWithDurationsInSeconds() {
        DreamTpConfig config = parse("""
                newcomer:
                  waves:
                    - at-playtime: 0m
                      visits: 3
                    - at-playtime: 3m
                      visits: 3
                    - at-playtime: 1h
                      visits: 5
                """);

        assertEquals(
                java.util.List.of(
                        new NewcomerSettings.Wave(0, 3),
                        new NewcomerSettings.Wave(180, 3),
                        new NewcomerSettings.Wave(3600, 5)),
                config.newcomer().waves());
    }

    @Test
    void secondsAreAcceptedToo() {
        DreamTpConfig config = parse("newcomer:\n  waves:\n    - { at-playtime: 45s, visits: 1 }\n");

        assertEquals(java.util.List.of(new NewcomerSettings.Wave(45, 1)), config.newcomer().waves());
    }

    @Test
    void noWavesConfiguredMeansTheFeatureIsOff() {
        assertTrue(parse("").newcomer().waves().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "'{ at-playtime: soon, visits: 3 }',newcomer.waves[0].at-playtime: must be a duration like 30s, 3m or 1h (got 'soon')",
            "'{ at-playtime: 3, visits: 3 }',newcomer.waves[0].at-playtime: must be a duration",
            "'{ visits: 3 }',newcomer.waves[0].at-playtime: is required",
            "'{ at-playtime: 3m }',newcomer.waves[0].visits: is required",
            "'{ at-playtime: 3m, visits: many }',newcomer.waves[0].visits: must be a whole number (got 'many')",
            "'{ at-playtime: 3m, visits: 0 }',newcomer.waves[0].visits: must be at least 1 (got 0)",
    })
    void rejectsInvalidWaves(String wave, String expectedProblem) {
        String message = message("newcomer:\n  waves:\n    - " + wave + "\n");

        assertTrue(message.contains(expectedProblem), message);
    }

    @Test
    void rejectsWavesThatAreNotAList() {
        String message = message("newcomer:\n  waves: soon\n");

        assertTrue(message.contains("newcomer.waves: must be a list of waves"), message);
    }

    @Test
    void rejectsALaterWaveThatIsDueBeforeAnEarlierOne() {
        String message = message("""
                newcomer:
                  waves:
                    - { at-playtime: 10m, visits: 3 }
                    - { at-playtime: 3m, visits: 3 }
                """);

        assertTrue(message.contains("newcomer.waves[1].at-playtime: must not be earlier than the previous wave"), message);
    }

    /*
     * eligibility.mode: [playtime-waves, bed-bounces-entry]   -> both ways are on
     * eligibility.mode: playtime                              -> a plain value is a list of one
     */

    @Test
    void eligibilityModeIsAListOfWays() {
        DreamTpConfig config = parse("eligibility:\n  mode: [playtime-waves, bed-bounces-entry]\n"
                + "newcomer:\n  waves:\n    - { at-playtime: 0m, visits: 3 }\n");

        assertEquals(
                Set.of(EligibilitySettings.Mode.PLAYTIME_WAVES, EligibilitySettings.Mode.BED_BOUNCES_ENTRY),
                config.eligibility().modes());
    }

    @Test
    void aPlainEligibilityModeStillWorksAsAListOfOne() {
        assertEquals(
                Set.of(EligibilitySettings.Mode.FIRST_JOIN),
                parse("eligibility:\n  mode: first-join\n").eligibility().modes());
    }

    @Test
    void eligibilityDefaultsToPlaytime() {
        assertEquals(Set.of(EligibilitySettings.Mode.PLAYTIME), parse("").eligibility().modes());
    }

    @Test
    void rejectsAnUnknownWayInTheList() {
        String message = message("eligibility:\n  mode: [first-join, sleeping]\n");

        assertTrue(message.contains("eligibility.mode: unknown value 'sleeping'"), message);
        assertTrue(message.contains("bed-bounces-entry") && message.contains("playtime-waves"), message);
    }

    @Test
    void rejectsAnEmptyList() {
        String message = message("eligibility:\n  mode: []\n");

        assertTrue(message.contains("eligibility.mode: must list at least one mode"), message);
    }

    @Test
    void playtimeWavesNeedConfiguredWaves() {
        String message = message("eligibility:\n  mode: [playtime-waves]\n");

        assertTrue(message.contains("eligibility.mode: playtime-waves needs at least one wave in newcomer.waves"), message);
    }

    @Test
    void playtimeThresholdIsCheckedOnlyWhenPlaytimeIsListed() {
        assertDoesNotThrow(() -> parse("eligibility:\n  mode: [first-join]\n  max-playtime-hours: 0\n"));
        assertTrue(message("eligibility:\n  mode: [first-join, playtime]\n  max-playtime-hours: 0\n")
                .contains("eligibility.max-playtime-hours: must be greater than 0"));
    }

    @Test
    void bedBouncesAreReadFromTheirOwnSection() {
        DreamTpConfig config = parse("bed-bounces:\n  enabled: false\n  count: 5\n  max-gap-millis: 800\n");

        assertEquals(new BedBouncesSettings(false, 5, 800), config.bedBounces());
    }

    @ParameterizedTest
    @CsvSource({
            "bed-bounces.count,0,at least 1",
            "bed-bounces.max-gap-millis,0,at least 1",
    })
    void rejectsOutOfRangeBedBounces(String path, String value, String expected) {
        assertTrue(message(nested(path, value)).contains(path + ": must be " + expected), path);
    }

    /** {@code a.b.c} / {@code v} -> nested YAML, so the tests can address keys by their full path. */
    private static String nested(String path, String value) {
        String[] parts = path.split("\\.");
        StringBuilder yaml = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            yaml.append("  ".repeat(i)).append(parts[i]).append(':');
            yaml.append(i == parts.length - 1 ? " " + value : "").append('\n');
        }
        return yaml.toString();
    }

    /*
     * shared-dreams: absent                       -> off, as if the feature did not exist
     * shared-dreams: { enabled: true, ... }       -> every option is read from its own key (kebab-case values)
     */

    @Test
    void sharedDreamsAreOffByDefault() {
        assertFalse(parse("").sharedDreams().enabled());
    }

    @Test
    void onTriggerTpCannotBeIndependentBecauseSharingIsTurnedOffWithEnabled() {
        String message = message("shared-dreams:\n  on-trigger-tp: independent\n");

        assertTrue(message.contains("shared-dreams.on-trigger-tp: must be one or all (got independent)"), message);
        assertDoesNotThrow(() -> parse("shared-dreams:\n  on-timer-tp: independent\n"));
    }

    @Test
    void sharedDreamsOptionsAreReadFromTheirOwnKeys() {
        DreamTpConfig config = parse("""
                shared-dreams:
                  enabled: true
                  tp-mode: to-point
                  join-target: most-recent
                  on-trigger-tp: one
                  on-timer-tp: all
                  all-point-selection: everyone
                  recent-point-window: 5
                """);

        assertEquals(
                new SharedDreamsSettings(
                        true,
                        SharedDreamsSettings.TpMode.TO_POINT,
                        SharedDreamsSettings.JoinTarget.MOST_RECENT,
                        SharedDreamsSettings.TransitionShare.ONE,
                        SharedDreamsSettings.TransitionShare.ALL,
                        SharedDreamsSettings.AllPointSelection.EVERYONE,
                        5),
                config.sharedDreams());
    }

    /*
     * finish.mode: playtime                                   -> a plain value is a list of one (as before)
     * finish.mode: [points-exhausted, playtime, max-visits: 5]  -> every listed way ends a dream;
     *                                                              the number sits in its own item
     * finish.mode: [max-visits]                               -> rejected: it needs its number
     */

    @Test
    void finishModeDefaultsToPointsExhaustedWithoutAVisitLimit() {
        FinishSettings finish = parse("").finish();

        assertEquals(Set.of(FinishSettings.Mode.POINTS_EXHAUSTED), finish.modes());
        assertEquals(0, finish.maxVisits());
    }

    @Test
    void finishModeIsAListAndMaxVisitsCarriesItsNumber() {
        FinishSettings finish = parse("""
                finish:
                  mode:
                    - points-exhausted
                    - playtime
                    - max-visits: 5
                  max-playtime-hours: 1
                """).finish();

        assertEquals(
                Set.of(FinishSettings.Mode.POINTS_EXHAUSTED, FinishSettings.Mode.PLAYTIME, FinishSettings.Mode.MAX_VISITS),
                finish.modes());
        assertEquals(5, finish.maxVisits());
    }

    @Test
    void maxVisitsAloneIsEnoughAndNeedsNoOtherMode() {
        FinishSettings finish = parse("finish:\n  mode:\n    - max-visits: 2\n").finish();

        assertEquals(Set.of(FinishSettings.Mode.MAX_VISITS), finish.modes());
        assertEquals(2, finish.maxVisits());
    }

    @Test
    void maxVisitsWithoutANumberIsRejected() {
        String message = message("finish:\n  mode: [points-exhausted, max-visits]\n");

        assertTrue(message.contains("finish.mode[1]: max-visits needs a number, write it as '- max-visits: 5'"), message);
    }

    @ParameterizedTest
    @CsvSource({
            "'max-visits: 0',finish.mode[max-visits]: must be at least 1 (got 0)",
            "'max-visits: -3',finish.mode[max-visits]: must be at least 1 (got -3)",
            "'max-visits: many',finish.mode[0].max-visits: must be a whole number (got 'many')",
            "'{ teleport: 3 }',finish.mode[0]: must be a mode or 'max-visits: <number>'",
    })
    void rejectsAnInvalidMaxVisitsItem(String item, String expectedProblem) {
        String message = message("finish:\n  mode:\n    - " + item + "\n");

        assertTrue(message.contains(expectedProblem), message);
    }

    @Test
    void rejectsAnEmptyFinishModeList() {
        assertTrue(message("finish:\n  mode: []\n").contains("finish.mode: must list at least one mode"));
    }

    /*
     * point-selection: absent                     -> random order, the last 1 visit avoided (as it always was)
     * point-selection: { mode: cyclic, random-order: false, ensure-last-points-uniq: 3 }  -> each key from its own place
     */

    @Test
    void pointSelectionDefaultsKeepTheOldBehaviour() {
        var selection = parse("").pointSelection();

        assertEquals(DreamTpConfig.PointSelectionSettings.Mode.FINITE, selection.mode());
        assertTrue(selection.randomOrder());
        assertEquals(1, selection.ensureLastPointsUniq());
    }

    @Test
    void pointSelectionOptionsAreReadFromTheirOwnKeys() {
        var selection = parse("""
                point-selection:
                  mode: cyclic
                  random-order: false
                  ensure-last-points-uniq: 3
                """).pointSelection();

        assertEquals(DreamTpConfig.PointSelectionSettings.Mode.CYCLIC, selection.mode());
        assertFalse(selection.randomOrder());
        assertEquals(3, selection.ensureLastPointsUniq());
    }
}
