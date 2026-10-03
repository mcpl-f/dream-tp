package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.util.List;
import java.util.Random;

/** Random points not yet visited in this dream, never repeating; {@code EXHAUSTED} once every registered point was. */
public final class FiniteRandomPointSelectionStrategy implements PointSelectionStrategy {

    private final Random random;

    public FiniteRandomPointSelectionStrategy() {
        this(new Random());
    }

    public FiniteRandomPointSelectionStrategy(Random random) {
        this.random = random;
    }

    @Override
    public PointSelectionResult select(PointSelectionContext context) {
        List<ShowcasePoint> unseen = context.points().stream()
                .filter(point -> !context.visitedPointIds().contains(point.getId()))
                .toList();
        if (unseen.isEmpty()) {
            return PointSelectionResult.exhausted();
        }
        return PointSelectionResult.point(unseen.get(random.nextInt(unseen.size())));
    }
}
