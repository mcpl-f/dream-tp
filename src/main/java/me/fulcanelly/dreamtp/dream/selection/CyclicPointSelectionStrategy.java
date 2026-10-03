package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Never runs out. In random order (the default) the next point is random but not one of the dream's last
 * {@code ensureLastPointsUniq} visits - as many of those as still leave a point to pick, so a single point may repeat.
 * With {@code random-order: false} it is the point after the one they were last at, in registration order, wrapping
 * around (the first point when they have been nowhere yet).
 */
public final class CyclicPointSelectionStrategy implements PointSelectionStrategy {

    private final boolean randomOrder;
    private final int ensureLastPointsUniq;
    private final Random random;

    public CyclicPointSelectionStrategy(boolean randomOrder, int ensureLastPointsUniq) {
        this(randomOrder, ensureLastPointsUniq, new Random());
    }

    public CyclicPointSelectionStrategy(boolean randomOrder, int ensureLastPointsUniq, Random random) {
        this.randomOrder = randomOrder;
        this.ensureLastPointsUniq = ensureLastPointsUniq;
        this.random = random;
    }

    @Override
    public int recentPointsNeeded() {
        return randomOrder ? ensureLastPointsUniq : 1;
    }

    @Override
    public PointSelectionResult select(PointSelectionContext context) {
        List<ShowcasePoint> points = context.points();
        if (points.isEmpty()) {
            return PointSelectionResult.exhausted();
        }
        return PointSelectionResult.point(randomOrder ? randomPoint(context) : nextInOrder(context));
    }

    private ShowcasePoint randomPoint(PointSelectionContext context) {
        List<Long> recent = context.recentPointIds();
        List<ShowcasePoint> candidates = context.points();
        for (int avoided = Math.min(ensureLastPointsUniq, recent.size()); avoided >= 0; avoided--) {
            Set<Long> avoid = new HashSet<>(recent.subList(0, avoided));
            candidates = context.points().stream().filter(point -> !avoid.contains(point.getId())).toList();
            if (!candidates.isEmpty()) {
                break;
            }
        }
        return candidates.get(random.nextInt(candidates.size()));
    }

    private ShowcasePoint nextInOrder(PointSelectionContext context) {
        List<ShowcasePoint> points = context.points();
        if (context.recentPointIds().isEmpty()) {
            return points.get(0);
        }
        long last = context.recentPointIds().get(0);
        for (int i = 0; i < points.size(); i++) {
            if (points.get(i).getId() == last) {
                return points.get((i + 1) % points.size());
            }
        }
        return points.get(0);       // the point they were last at has been removed since
    }
}
