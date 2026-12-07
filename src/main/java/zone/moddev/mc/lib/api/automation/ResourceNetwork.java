package zone.moddev.mc.lib.api.automation;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Per-level undirected graph. Neighbours must be discoverable without loading a
 * chunk. Call invalidate on topology changes, including chunk load and unload.
 */
public final class ResourceNetwork<N> {
    private final Predicate<N> loaded;
    private final Function<N, ? extends Iterable<N>> adjacent;
    private final Map<N, Set<N>> components = new HashMap<>();
    public ResourceNetwork(Predicate<N> loaded,
        Function<N, ? extends Iterable<N>> adjacent) {
        this.loaded = loaded;
        this.adjacent = adjacent;
    }
    public void invalidate() {
        components.clear();
    }
    public Set<N> component(N start) {
        if (!loaded.test(start))
            return Set.of();
        var cached = components.get(start);
        if (cached != null && cached.stream().allMatch(loaded))
            return cached;
        if (cached != null)
            invalidate();
        var nodes = Set.copyOf(search(start, null).keySet());
        nodes.forEach(n -> components.put(n, nodes));
        return nodes;
    }
    /** Both endpoints are included. Empty means unreachable. */
    public List<N> path(N start, N end) {
        if (!loaded.test(start) || !loaded.test(end))
            return List.of();
        var previous = search(start, end);
        if (!previous.containsKey(end))
            return List.of();
        var result = new ArrayDeque<N>();
        for (N n = end; !n.equals(start); n = previous.get(n))
            result.addFirst(n);
        result.addFirst(start);
        return List.copyOf(result);
    }
    /**
     * Breadth-first predecessor snapshot in visitation order. The root points
     * to itself.
     */
    public Map<N, N> routes(N start) {
        return loaded.test(start)
            ? java.util.Collections.unmodifiableMap(search(start, null))
            : Map.of();
    }
    private Map<N, N> search(N start, N end) {
        var previous = new java.util.LinkedHashMap<N, N>();
        var queue = new ArrayDeque<N>();
        previous.put(start, start);
        queue.add(start);
        while (!queue.isEmpty()) {
            N node = queue.remove();
            if (node.equals(end))
                break;
            for (N next : adjacent.apply(node))
                if (loaded.test(next)
                    && previous.putIfAbsent(next, node) == null)
                    queue.add(next);
        }
        return previous;
    }
}
