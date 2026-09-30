package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.util.List;
import java.util.Random;

/** Random indefinitely; with more than one point it never picks the same point twice in a row. */
public final class CyclicRandomPointSelectionStrategy implements PointSelectionStrategy {

    private final Random random;

    public CyclicRandomPointSelectionStrategy() {
        this(new Random());
    }

    public CyclicRandomPointSelectionStrategy(Random random) {
        this.random = random;
    }

    @Override
    public PointSelectionResult select(PointSelectionContext context) {
        List<ShowcasePoint> points = context.points();
        if (points.isEmpty()) {
            return PointSelectionResult.exhausted();
        }

        List<ShowcasePoint> candidates = points.stream()
                .filter(point -> context.lastPointId() == null || point.getId() != context.lastPointId())
                .toList();
        if (candidates.isEmpty()) {
            candidates = points;
        }
        return PointSelectionResult.point(candidates.get(random.nextInt(candidates.size())));
    }
}
