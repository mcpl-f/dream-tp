package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Weighted-random pick among showcase points: {@code weight = 1 / (1 + visits * penalty)},
 * so previously-visited points stay selectable but come up less often. Never repeats the
 * immediately previous point unless it's the only one registered.
 */
public final class ShowcasePointSelector {

    private static final double VISIT_PENALTY = 1.0;

    private final Random random;

    public ShowcasePointSelector() {
        this(new Random());
    }

    /** Package-private: lets tests inject a seeded/deterministic {@link Random}. */
    ShowcasePointSelector(Random random) {
        this.random = random;
    }

    public Optional<ShowcasePoint> select(
            List<ShowcasePoint> points, Map<Long, Integer> visitCounts, Long excludePointId) {
        if (points.isEmpty()) {
            return Optional.empty();
        }

        List<ShowcasePoint> candidates = points.stream()
                .filter(point -> excludePointId == null || point.getId() != excludePointId)
                .toList();
        if (candidates.isEmpty()) {
            candidates = points;
        }

        double[] weights = new double[candidates.size()];
        double totalWeight = 0.0;
        for (int i = 0; i < candidates.size(); i++) {
            int visits = visitCounts.getOrDefault(candidates.get(i).getId(), 0);
            weights[i] = 1.0 / (1 + visits * VISIT_PENALTY);
            totalWeight += weights[i];
        }

        double roll = random.nextDouble() * totalWeight;
        double cumulative = 0.0;
        for (int i = 0; i < candidates.size(); i++) {
            cumulative += weights[i];
            if (roll <= cumulative) {
                return Optional.of(candidates.get(i));
            }
        }
        return Optional.of(candidates.get(candidates.size() - 1));
    }
}
