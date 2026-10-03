package me.fulcanelly.dreamtp.dream.selection;

import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.util.List;
import java.util.Set;

/**
 * @param points          every registered point, in registration order
 * @param visitedPointIds points this player has already arrived at in the current dream (not in earlier ones)
 * @param recentPointIds  the points of this dream's latest visits, newest first - as many as the strategy asked for
 *                        with {@link PointSelectionStrategy#recentPointsNeeded()}, fewer if the dream has had fewer
 */
public record PointSelectionContext(List<ShowcasePoint> points, Set<Long> visitedPointIds, List<Long> recentPointIds) {}
