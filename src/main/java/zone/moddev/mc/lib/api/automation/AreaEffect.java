package zone.moddev.mc.lib.api.automation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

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
 * Callbacks and their validity checks are only for use during this dispatch.
 */
@EventBusSubscriber(modid = "mmdlib")
public final class AreaEffect<K, V> {
    private static final Map<ServerLevel, Frame> FRAMES = new IdentityHashMap<>();

    public record Source<V>(BlockEntity host, AABB bounds, V value,
        BooleanSupplier active) {
    }

    private record Target<V>(BlockEntity host, BooleanSupplier active,
        BiConsumer<List<Source<V>>, BooleanSupplier> apply) {
    }

    private static final class Frame {
        private final Map<AreaEffect<?, ?>, Map<?, ? extends Group<?>>> effects = new IdentityHashMap<>();

        // Each instance uniquely determines both type arguments of its groups.
        @SuppressWarnings("unchecked")
        <K, V> Group<V> group(AreaEffect<K, V> effect, K key) {
            var groups = (Map<K, Group<V>>) effects.computeIfAbsent(effect,
                unused -> new HashMap<K, Group<V>>());
            return groups.computeIfAbsent(key, unused -> new Group<>());
        }
    }

    private static final class Group<V> {
        final List<Source<V>> sources = new ArrayList<>();
        final List<Target<V>> targets = new ArrayList<>();
        final List<Runnable> completions = new ArrayList<>();

        void dispatch() {
            for (var target : targets) {
                if (!target.active.getAsBoolean())
                    continue;
                var pos = target.host.getBlockPos();
                var matches = sources
                    .stream().filter(s -> s.bounds.contains(pos.getX(),
                        pos.getY(), pos.getZ()) && s.active.getAsBoolean())
                    .toList();
                target.apply.accept(matches, target.active);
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
        var group = FRAMES.computeIfAbsent(level, unused -> new Frame())
            .group(this, key);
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
        var group = FRAMES.computeIfAbsent(level, unused -> new Frame())
            .group(this, key);
        group.targets
            .add(new Target<>(host, active(level, host, enabled), apply));
    }

    private static BooleanSupplier active(ServerLevel level, BlockEntity host,
        BooleanSupplier enabled) {
        return () -> !host.isRemoved() && host.getLevel() == level
            && level.hasChunkAt(host.getBlockPos())
            && level.getBlockEntity(host.getBlockPos()) == host
            && enabled.getAsBoolean();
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
        var frame = FRAMES.remove(level);
        if (frame == null)
            return;
        for (var groups : frame.effects.values())
            for (var group : groups.values())
                group.dispatch();
    }
}
