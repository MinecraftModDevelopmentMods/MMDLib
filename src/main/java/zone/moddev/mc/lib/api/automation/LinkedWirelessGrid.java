package zone.moddev.mc.lib.api.automation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Only ticking endpoints participate. The frame is drained at the end of each
 * level tick.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "mmdlib")
public final class LinkedWirelessGrid {
    private static final Map<ServerLevel, LinkedWirelessGrid> FRAMES = new WeakHashMap<>();
    private final Map<Long, List<Source>> chunks = new HashMap<>();
    private final List<Sink> receivers = new ArrayList<>();
    private int maxRange;

    public static final class Link {
        public BlockPos source;
        public int received;
        public long totalReceived;
    }
    private record Source(BlockEntity host, Object color, int rate, AABB bounds,
        IntUnaryOperator extract, BooleanSupplier valid, List<Sink> targets,
        java.util.function.Consumer<java.util.Set<BlockPos>> report) {
    }
    private record Sink(BlockEntity host, Object color, int rate,
        IEnergyStorage storage, Link link, BooleanSupplier valid) {
    }

    public static void emit(BlockEntity host, Object color, int rate, int range,
        AABB bounds,
        java.util.function.Consumer<java.util.Set<BlockPos>> targets,
        IntUnaryOperator extract, BooleanSupplier valid) {
        if (!(host.getLevel() instanceof ServerLevel level))
            return;
        var frame = FRAMES.computeIfAbsent(level,
            ignored -> new LinkedWirelessGrid());
        frame.maxRange = Math.max(frame.maxRange, range);
        frame.chunks
            .computeIfAbsent(new ChunkPos(host.getBlockPos()).toLong(),
                ignored -> new ArrayList<>())
            .add(new Source(host, color, rate, bounds, extract, valid,
                new ArrayList<>(), targets));
    }

    public static void receive(BlockEntity host, Object color, int rate,
        IEnergyStorage storage, Link link, BooleanSupplier valid) {
        if (host.getLevel() instanceof ServerLevel level)
            FRAMES.computeIfAbsent(level,
                ignored -> new LinkedWirelessGrid()).receivers
                .add(new Sink(host, color, rate, storage, link, valid));
    }

    private Source find(Sink sink) {
        var pos = sink.host.getBlockPos();
        double best = Double.POSITIVE_INFINITY;
        Source nearest = null;
        for (int x = (pos.getX() - maxRange) >> 4; x <= (pos.getX()
            + maxRange) >> 4; x++) {
            for (int z = (pos.getZ() - maxRange) >> 4; z <= (pos.getZ()
                + maxRange) >> 4; z++) {
                for (var source : chunks.getOrDefault(ChunkPos.asLong(x, z),
                    List.of())) {
                    var other = source.host.getBlockPos();
                    if (!java.util.Objects.equals(source.color, sink.color)
                        || !source.bounds.contains(pos.getX(), pos.getY(),
                            pos.getZ())
                        || source.host.isRemoved()
                        || !source.valid.getAsBoolean())
                        continue;
                    if (other.equals(sink.link.source))
                        return source;
                    double distance = pos.distSqr(other);
                    if (distance < best || distance == best && (nearest == null
                        || other.compareTo(nearest.host.getBlockPos()) < 0)) {
                        nearest = source;
                        best = distance;
                    }
                }
            }
        }
        return nearest;
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void unload(
        net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level)
            FRAMES.remove(level);
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void finishTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level))
            return;
        var frame = FRAMES.remove(level);
        if (frame == null)
            return;
        for (var sink : frame.receivers) {
            sink.link.received = 0;
            var source = sink.host.isRemoved() || !sink.valid.getAsBoolean()
                ? null
                : frame.find(sink);
            sink.link.source = source == null
                ? null
                : source.host.getBlockPos();
            if (source != null)
                source.targets.add(sink);
        }
        for (var sources : frame.chunks.values()) {
            for (var source : sources) {
                source.report.accept(
                    source.targets.stream().map(sink -> sink.host.getBlockPos())
                        .collect(Collectors.toUnmodifiableSet()));
                int budget = source.rate;
                int size = source.targets.size();
                for (int i = 0; i < size && budget > 0; i++) {
                    var sink = source.targets.get(
                        (int) Math.floorMod(level.getGameTime() + i, size));
                    // All sinks are our own buffers. Debit only their
                    // advertised space; credit only actual extraction.
                    int space = sink.storage
                        .receiveEnergy(Math.min(budget, sink.rate), true);
                    if (space <= 0)
                        continue;
                    int extracted = source.extract.applyAsInt(space);
                    sink.link.received = sink.storage.receiveEnergy(extracted,
                        false);
                    sink.link.totalReceived += sink.link.received;
                    budget -= extracted;
                }
            }
        }
    }
}
