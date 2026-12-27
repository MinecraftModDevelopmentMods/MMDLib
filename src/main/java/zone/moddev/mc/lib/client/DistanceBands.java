package zone.moddev.mc.lib.client;

import java.util.List;

/**
 * Near-to-far levels with hysteresis. The last threshold is a hard visibility
 * cap. A hidden object must move a full dead band inside the cap before
 * reappearing.
 */
public final class DistanceBands<T> {
    private final List<T> levels;
    private final double[] near, far, initial;

    public DistanceBands(List<T> levels, double margin, double... limits) {
        this.levels = List.copyOf(levels);
        if (limits.length == 0 || levels.size() != limits.length + 1
            || levels.stream().distinct().count() != levels.size()
            || !Double.isFinite(margin) || margin < 0)
            throw new IllegalArgumentException(
                "Expected distinct levels, one more level than thresholds and a nonnegative margin");
        near = new double[limits.length];
        far = new double[limits.length];
        initial = new double[limits.length];
        for (int i = 0; i < limits.length; i++) {
            double limit = limits[i];
            boolean last = i == limits.length - 1;
            double entry = limit - (last ? 2 : 1) * margin;
            if (!Double.isFinite(limit)
                || entry <= (i == 0 ? 0 : limits[i - 1] + margin))
                throw new IllegalArgumentException(
                    "Distance bands must be positive, ordered and non-overlapping");
            initial[i] = limit * limit;
            near[i] = entry * entry;
            double exit = last ? limit : limit + margin;
            far[i] = exit * exit;
        }
    }

    /**
     * Pass null on the first frame. State belongs to the rendered object, not
     * the policy.
     */
    public T select(double squaredDistance, T previous) {
        int prior = previous == null ? -1 : levels.indexOf(previous);
        for (int i = 0; i < initial.length; i++) {
            double threshold = prior < 0
                ? initial[i]
                : prior <= i ? far[i] : near[i];
            if (squaredDistance < threshold)
                return levels.get(i);
        }
        return levels.getLast();
    }
}
