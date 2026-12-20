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
            int left = budget - moved;
            var active = new java.util.ArrayList<>(ports.subList(start, end));
            active.removeIf(port -> port.endpoint.limit() == 0);
            while (left > 0 && !active.isEmpty()) {
                int portion = left / active.size();
                if (portion == 0) {
                    // Only peers with spare capacity participate in the
                    // remainder rotation.
                    int offset = Math.floorMod(tick, active.size());
                    for (int i = 0; i < left; i++)
                        active.get((i + offset) % active.size()).share++;
                    break;
                }
                for (var port : active) {
                    int grant = Math.min(port.endpoint.limit() - port.share,
                        portion);
                    port.share += grant;
                    left -= grant;
                }
                active.removeIf(port -> port.share == port.endpoint.limit());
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
