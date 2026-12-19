package zone.moddev.mc.lib.api.automation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Share one instance per effect. Register participating blocks once per server
 * tick. Matching is local to this instance, level and key. Each live target
 * receives all covering sources (possibly none), then live sources finish.
 * Registrations during or after dispatch are ignored for the rest of that tick.
 * Callbacks and their validity checks are only for use during this dispatch.
 */
@EventBusSubscriber(modid = "mmdlib")
public final class AreaEffect<K, V> {
    private static final Map<ServerLevel, Frame> FRAMES = new IdentityHashMap<>();

    public record Source<V>(BlockEntity host, AABB bounds, V value,
        BooleanSupplier active) {
    }

    private record Target<V>(BlockPos pos, BooleanSupplier active,
        List<Source<V>> matches,
        BiConsumer<List<Source<V>>, BooleanSupplier> apply) {
    }

    static final class Frame {
        private final Map<AreaEffect<?, ?>, Map<?, ? extends Group<?>>> effects = new IdentityHashMap<>();

        private int tick;
        private boolean closed;

        Frame at(int currentTick) {
            if (tick != currentTick) {
                effects.clear();
                tick = currentTick;
                closed = false;
            }
            return this;
        }

        void finish() {
            if (closed)
                return;
            closed = true;
            try {
                for (var groups : effects.values())
                    for (var group : groups.values())
                        group.dispatch();
            } finally {
                effects.clear();
            }
        }

        // Each instance uniquely determines both type arguments of its groups.
        @SuppressWarnings("unchecked")
        <K, V> Group<V> group(AreaEffect<K, V> effect, K key) {
            if (closed)
                return null;
            var groups = (Map<K, Group<V>>) effects.computeIfAbsent(effect,
                unused -> new HashMap<K, Group<V>>());
            return groups.computeIfAbsent(key, unused -> new Group<>());
        }
    }

    static final class Group<V> {
        final List<Source<V>> sources = new ArrayList<>();
        final List<Runnable> completions = new ArrayList<>();
        private final List<Target<V>> targets = new ArrayList<>();
        private final NavigableMap<Integer, NavigableMap<Integer, List<Target<V>>>> chunks = new TreeMap<>();

        void target(BlockPos pos, BooleanSupplier active,
            BiConsumer<List<Source<V>>, BooleanSupplier> apply) {
            var target = new Target<V>(pos, active, new ArrayList<>(), apply);
            targets.add(target);
            chunks.computeIfAbsent(pos.getX() >> 4, unused -> new TreeMap<>())
                .computeIfAbsent(pos.getZ() >> 4, unused -> new ArrayList<>())
                .add(target);
        }

        // Only visit occupied chunks within this source's bounds. A distant or
        // unusually large source cannot expand any other source's search.
        private void match(Source<V> source) {
            var b = source.bounds;
            var columns = chunks.subMap(chunk(b.minX), true, chunk(b.maxX),
                true);
            for (var column : columns.values()) {
                var rows = column.subMap(chunk(b.minZ), true, chunk(b.maxZ),
                    true);
                for (var row : rows.values()) {
                    for (var target : row) {
                        var pos = target.pos;
                        if (b.contains(pos.getX(), pos.getY(), pos.getZ()))
                            target.matches.add(source);
                    }
                }
            }
        }

        private static int chunk(double coordinate) {
            return ((int) Math.floor(coordinate)) >> 4;
        }

        void dispatch() {
            sources.forEach(this::match);
            // Preserve registration order for consumers distributing a shared
            // budget.
            for (var target : targets) {
                if (!target.active.getAsBoolean())
                    continue;
                target.matches.removeIf(s -> !s.active.getAsBoolean());
                target.apply.accept(List.copyOf(target.matches), target.active);
            }
            completions.forEach(Runnable::run);
        }
    }

    /** Bounds use integer block positions with an exclusive maximum. */
    public void source(BlockEntity host, K key, AABB bounds, V value,
        BooleanSupplier enabled) {
        source(host, key, bounds, value, enabled, null);
    }

    /** Finish runs even if no target selected this source. */
    public void source(BlockEntity host, K key, AABB bounds, V value,
        BooleanSupplier enabled, Consumer<Source<V>> finish) {
        if (!(host.getLevel() instanceof ServerLevel level))
            return;
        var group = frame(level).group(this, key);
        if (group == null)
            return;
        var source = new Source<>(host, bounds, value,
            active(level, host, enabled));
        group.sources.add(source);
        if (finish != null)
            group.completions.add(() -> {
                if (source.active.getAsBoolean())
                    finish.accept(source);
            });
    }

    /**
     * Recheck the supplied target guard when deferring work to a source's
     * finish callback.
     */
    public void target(BlockEntity host, K key, BooleanSupplier enabled,
        BiConsumer<List<Source<V>>, BooleanSupplier> apply) {
        if (!(host.getLevel() instanceof ServerLevel level))
            return;
        var group = frame(level).group(this, key);
        if (group == null)
            return;
        group.target(host.getBlockPos(), active(level, host, enabled), apply);
    }

    private static BooleanSupplier active(ServerLevel level, BlockEntity host,
        BooleanSupplier enabled) {
        return () -> !host.isRemoved() && host.getLevel() == level
            && level.hasChunkAt(host.getBlockPos())
            && level.getBlockEntity(host.getBlockPos()) == host
            && enabled.getAsBoolean();
    }

    private static Frame frame(ServerLevel level) {
        return FRAMES.computeIfAbsent(level, unused -> new Frame())
            .at(level.getServer().getTickCount());
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level)
            FRAMES.remove(level);
    }

    @SubscribeEvent
    public static void finishTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level))
            return;
        frame(level).finish();
    }
}
