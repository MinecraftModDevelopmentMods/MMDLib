package zone.moddev.mc.lib.api.automation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import zone.moddev.mc.lib.api.capabilities.EnergyBuffer;

/**
 * Register each active port once per server tick. Use a namespaced matching key
 * shared by compatible ports.
 */
@EventBusSubscriber(modid = "mmdlib")
public final class WirelessGrid {
    private WirelessGrid() {
    }
    private static final java.util.Map<ServerLevel, Frame> frames = new java.util.IdentityHashMap<>();
    private static final class Frame {
        final long tick;
        final List<Port> sources = new ArrayList<>(), sinks = new ArrayList<>();
        Frame(long tick) {
            this.tick = tick;
        }
    }
    private static final class Port {
        final BlockEntity host;
        final Object key;
        final EnergyBuffer energy;
        final int range;
        long remaining;
        final BooleanSupplier enabled;
        final LongConsumer overflow;
        Port(BlockEntity host, Object key, EnergyBuffer energy, int range,
            long limit, BooleanSupplier enabled, LongConsumer overflow) {
            this.host = host;
            this.key = java.util.Objects.requireNonNull(key);
            this.energy = energy;
            this.range = range;
            remaining = limit;
            this.enabled = enabled;
            this.overflow = overflow;
        }
        boolean active(ServerLevel level) {
            return remaining > 0 && !host.isRemoved()
                && host.getLevel() == level
                && level.hasChunkAt(host.getBlockPos())
                && level.getBlockEntity(host.getBlockPos()) == host
                && enabled.getAsBoolean();
        }
    }
    /** Persist any rejected FE that no longer fits in the source buffer. */
    public static void emit(BlockEntity owner, Object key, EnergyBuffer storage,
        int range, long limit, BooleanSupplier enabled, LongConsumer overflow) {
        register(owner, key, storage, range, limit, enabled,
            java.util.Objects.requireNonNull(overflow));
    }

    public static void receive(BlockEntity owner, Object key,
        EnergyBuffer storage, int range, long limit, BooleanSupplier enabled) {
        register(owner, key, storage, range, limit, enabled, null);
    }

    private static void register(BlockEntity owner, Object key,
        EnergyBuffer storage, int range, long limit, BooleanSupplier enabled,
        LongConsumer overflow) {
        if (!(owner.getLevel() instanceof ServerLevel level) || limit <= 0
            || range < 0)
            return;
        var frame = frames.compute(level,
            (l, f) -> f != null && f.tick == l.getGameTime()
                ? f
                : new Frame(l.getGameTime()));
        var ports = overflow == null ? frame.sinks : frame.sources;
        ports.add(
            new Port(owner, key, storage, range, limit, enabled, overflow));
    }
    @SubscribeEvent
    public static void unload(
        net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level)
            frames.remove(level);
    }
    @SubscribeEvent
    public static void finish(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level))
            return;
        var f = frames.remove(level);
        if (f == null || f.tick != level.getGameTime() || f.sinks.isEmpty()
            || f.sources.isEmpty())
            return;
        java.util.Collections.rotate(f.sources,
            Math.floorMod(f.tick, f.sources.size()));
        java.util.Collections.rotate(f.sinks,
            Math.floorMod(f.tick, f.sinks.size()));
        for (var source : f.sources)
            for (var sink : f.sinks) {
                if (!source.active(level) || source.energy.stored() == 0)
                    break;
                if (source.host == sink.host || source.energy == sink.energy
                    || !source.key.equals(sink.key) || !sink.active(level))
                    continue;
                double radius = Math.min(source.range, sink.range);
                if (source.host.getBlockPos()
                    .distSqr(sink.host.getBlockPos()) > radius * radius)
                    continue;
                long moved = transfer(source.energy, sink.energy,
                    Math.min(source.remaining, sink.remaining),
                    () -> source.active(level) && sink.active(level),
                    source.overflow);
                source.remaining -= moved;
                sink.remaining -= moved;
            }
    }
    static long transfer(EnergyBuffer from, EnergyBuffer to, long limit,
        BooleanSupplier active, LongConsumer overflow) {
        long space = to.insert(limit, true);
        if (space <= 0 || !active.getAsBoolean())
            return 0;
        long available = from.extract(space, false);
        // Extraction publishes storage changes synchronously. An observer
        // may disconnect either endpoint or fill either buffer.
        long moved = active.getAsBoolean() ? to.insert(available, false) : 0;
        if (available > moved) {
            long rejected = available - moved;
            long excess = rejected - from.refundExtraction(rejected);
            if (excess > 0)
                overflow.accept(excess);
        }
        return moved;
    }
}
