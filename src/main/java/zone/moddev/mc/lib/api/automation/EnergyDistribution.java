package zone.moddev.mc.lib.api.automation;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntUnaryOperator;
public final class EnergyDistribution {
    private EnergyDistribution() {
    }
    /**
     * Supply the simulated capacity, then execute once for the granted share.
     */
    public record Endpoint(int priority, int limit, IntUnaryOperator execute) {
        public Endpoint {
            if (limit < 0)
                throw new IllegalArgumentException();
        }
    }
    private static final class Port {
        final Endpoint endpoint;
        final int priority;
        int share;
        Port(Endpoint endpoint) {
            this.endpoint = endpoint;
            priority = endpoint.priority();
        }
    }
    private static final Comparator<Port> PRIORITY = Comparator
        .comparingInt((Port p) -> p.priority).reversed();
    /**
     * Water-fill each priority band. Redistribute capped shares before
     * executing once per handler.
     */
    public static int distribute(List<Endpoint> endpoints, int budget,
        long tick) {
        if (budget < 0)
            throw new IllegalArgumentException();
        var ports = new java.util.ArrayList<Port>();
        endpoints.forEach(e -> ports.add(new Port(e)));
        ports.sort(PRIORITY);
        int moved = 0;
        for (int start = 0; start < ports.size() && moved < budget;) {
            int end = start + 1;
            while (end < ports.size()
                && ports.get(end).priority == ports.get(start).priority)
                end++;
            int size = end - start;
            int offset = Math.floorMod(tick, size);
            int left = budget - moved;
            int active = size;
            for (int i = start; i < end; i++)
                ports.get(i).share = 0;
            while (left > 0 && active > 0) {
                // Resolve caps before assigning indivisible FE, or the same
                // peer can win two remainders.
                int portion = Math.max(1, left / active);
                active = 0;
                for (int i = 0; i < size && left > 0; i++) {
                    var port = ports.get(start + (i + offset) % size);
                    int limit = port.endpoint.limit();
                    if (port.share >= limit)
                        continue;
                    int grant = Math.min(limit - port.share, portion);
                    port.share += grant;
                    left -= grant;
                    if (port.share < limit)
                        active++;
                }
            }
            for (int i = start; i < end; i++) {
                var port = ports.get(i);
                if (port.share > 0) {
                    int actual = port.endpoint.execute().applyAsInt(port.share);
                    if (actual < 0 || actual > port.share)
                        throw new IllegalStateException(
                            "Port violated transfer bounds");
                    moved += actual;
                }
            }
            start = end;
        }
        return moved;
    }
}
