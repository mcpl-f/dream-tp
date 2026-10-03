package me.fulcanelly.dreamtp.dream;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.PointVisit;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Decides which sleeping player another one should join; moving anyone stays {@link DreamCoordinator}'s job.
 * There is no shared state: the sleepers are whatever online players currently have a live dream, handed in by the caller.
 *
 * Only a sleeper that has already arrived somewhere (has a last point) can be joined. When a player is joined
 * to another sleeper after having moved on a while, the two must not have been at the same points lately:
 * their last {@code recent-point-window} points of the current dream may not overlap.
 */
@RequiredArgsConstructor
public final class SharedDreams {

    @Getter
    private final SharedDreamsSettings settings;
    private final PointVisitRepository visits;
    private final Random random;

    /** The sleeper a player who just started (or resumed) a dream joins, if there is one. */
    public Optional<DreamContext> joinTarget(DreamContext entrant, List<DreamContext> sleepers) {
        return candidates(entrant, sleepers).stream().findFirst();
    }

    /** The first sleeper whose recent points do not overlap with the mover's own, if there is one. */
    public Optional<DreamContext> meetingTarget(DreamContext mover, List<DreamContext> sleepers) throws SQLException {
        Set<Long> moverRecent = recentPoints(mover);
        for (DreamContext candidate : candidates(mover, sleepers)) {
            if (Collections.disjoint(moverRecent, recentPoints(candidate))) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /**
     * The sleeper everyone else can be gathered at: never the triggerer, and none of the players who would move
     * (all sleepers but the target) may share a recent point with it.
     */
    public Optional<DreamContext> gatherTarget(DreamContext triggerer, List<DreamContext> sleepers) throws SQLException {
        Map<UUID, Set<Long>> recent = new HashMap<>();
        for (DreamContext sleeper : sleepers) {
            recent.put(sleeper.session().getPlayerId(), recentPoints(sleeper));
        }

        for (DreamContext candidate : candidates(triggerer, sleepers)) {
            Set<Long> targetRecent = recent.get(candidate.session().getPlayerId());
            boolean everyoneElseIsApart = sleepers.stream()
                    .filter(mover -> mover != candidate)
                    .allMatch(mover -> Collections.disjoint(targetRecent, recent.get(mover.session().getPlayerId())));
            if (everyoneElseIsApart) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    // Sleepers other than the player themselves that have a stable point, in the order they are tried.
    private List<DreamContext> candidates(DreamContext self, List<DreamContext> sleepers) {
        List<DreamContext> candidates = new ArrayList<>();
        for (DreamContext sleeper : sleepers) {
            boolean isSelf = sleeper.session().getPlayerId().equals(self.session().getPlayerId());
            if (!isSelf && sleeper.session().getLastPointId() != null) {
                candidates.add(sleeper);
            }
        }
        switch (settings.joinTarget()) {
            case RANDOM -> Collections.shuffle(candidates, random);
            case MOST_RECENT -> candidates.sort(
                    Comparator.comparingLong((DreamContext sleeper) -> sleeper.session().getLastArrivalMillis()).reversed());
        }
        return candidates;
    }

    // Only the current dream counts: a dream's visits are its first "visitsDone" arrivals, so a window larger
    // than that would reach into earlier dreams of the same player (the event log has no dream id).
    private Set<Long> recentPoints(DreamContext sleeper) throws SQLException {
        int window = Math.min(settings.recentPointWindow(), sleeper.session().getVisitsDone());
        Set<Long> points = new HashSet<>();
        for (PointVisit visit : visits.recentVisits(sleeper.session().getPlayerId(), window)) {
            points.add(visit.pointId());
        }
        return points;
    }
}
