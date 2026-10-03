package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.util.List;
import java.util.Set;

/**
 * @param points          every registered point
 * @param visitedPointIds points this player has already arrived at in the current dream (not in earlier ones)
 * @param lastPointId     the point they most recently arrived at in this dream, or null
 */
public record PointSelectionContext(List<ShowcasePoint> points, Set<Long> visitedPointIds, Long lastPointId) {}
