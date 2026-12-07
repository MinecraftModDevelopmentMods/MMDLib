package zone.moddev.mc.lib.api.automation;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongUnaryOperator;

/**
 * Server-thread ledger. Key by backing slot/tank, including aliases. Use
 * immutable component-aware variant keys.
 */
public final class TransferReservations<K, V> {
    private final Map<K, Entry<V>> pending = new HashMap<>();
    private static final class Entry<V> {
        final V variant;
        long amount;
        Entry(V variant) {
            this.variant = variant;
        }
    }
    public long reserved(K key) {
        var entry = pending.get(key);
        return entry == null ? 0 : entry.amount;
    }
    /**
     * Simulation returns the total insertable amount including previous
     * reservations.
     */
    public Ticket reserve(K key, V variant, long request,
        LongUnaryOperator simulate) {
        java.util.Objects.requireNonNull(variant);
        if (request <= 0)
            throw new IllegalArgumentException();
        var entry = pending.get(key);
        if (entry != null && !entry.variant.equals(variant))
            return new Ticket(key, 0);
        long before = reserved(key);
        long grant = available(before, request, simulate);
        if (grant > 0)
            pending.computeIfAbsent(key,
                k -> new Entry<>(variant)).amount += grant;
        return new Ticket(key, grant);
    }
    /**
     * Calculate space against an existing in-flight snapshot without acquiring
     * a ticket.
     */
    public static long available(long before, long request,
        LongUnaryOperator simulate) {
        if (before < 0 || request < 0)
            throw new IllegalArgumentException();
        long offer = before + Math.min(Long.MAX_VALUE - before, request);
        return Math.max(0,
            Math.clamp(simulate.applyAsLong(offer), 0, offer) - before);
    }
    public final class Ticket implements AutoCloseable {
        private final K key;
        private long remaining;
        private Ticket(K key, long amount) {
            this.key = key;
            remaining = amount;
        }
        public long remaining() {
            return remaining;
        }
        /**
         * Account only for resources actually delivered. Close to cancel any
         * remainder.
         */
        public void delivered(long amount) {
            if (amount < 0 || amount > remaining)
                throw new IllegalArgumentException();
            if (amount == 0)
                return;
            remaining -= amount;
            var entry = pending.get(key);
            entry.amount -= amount;
            if (entry.amount == 0)
                pending.remove(key);
        }
        public void close() {
            delivered(remaining);
        }
    }
}
