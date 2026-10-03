package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.util.List;
import java.util.Random;

/**
 * Points not yet visited in this dream, never repeating; {@code EXHAUSTED} once every registered point was.
 * Which unvisited point comes next is random, or with {@code random-order: false} the first one in registration order.
 */
public final class FinitePointSelectionStrategy implements PointSelectionStrategy {

    private final boolean randomOrder;
    private final Random random;

    public FinitePointSelectionStrategy(boolean randomOrder) {
        this(randomOrder, new Random());
    }

    public FinitePointSelectionStrategy(boolean randomOrder, Random random) {
        this.randomOrder = randomOrder;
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
        return PointSelectionResult.point(unseen.get(randomOrder ? random.nextInt(unseen.size()) : 0));
    }
}
