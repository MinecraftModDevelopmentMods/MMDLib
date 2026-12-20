package zone.moddev.mc.lib.machine.neoforge;

import java.util.EnumSet;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.NeighborUpdater;

import net.neoforged.neoforge.event.EventHooks;

/** Both vanilla notification passes read destination blocks unconditionally. */
public final class MachineNeighbours {
    static final int STAGED = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private MachineNeighbours() {
    }

    static boolean placementLoaded(BlockPlaceContext context,
        boolean firesEvent) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        // NeoForge reads placedAgainst from the first snapshot, even when
        // replacing the clicked block and the support was never clicked.
        return level.hasChunkAt(pos) && (!firesEvent || level
            .hasChunkAt(pos.relative(context.getClickedFace().getOpposite())));
    }

    private static EnumSet<Direction> loaded(Level level, BlockPos pos) {
        var sides = EnumSet.allOf(Direction.class);
        sides.removeIf(side -> !level.hasChunkAt(pos.relative(side)));
        return sides;
    }

    // Comparator updates can reach two blocks through a conducting extension.
    static boolean comparatorEdge(Level level, BlockPos pos) {
        int x = pos.getX() & 15;
        int z = pos.getZ() & 15;
        return x < 2 && !level.hasChunkAt(pos.west(2))
            || x >= 14 && !level.hasChunkAt(pos.east(2))
            || z < 2 && !level.hasChunkAt(pos.north(2))
            || z >= 14 && !level.hasChunkAt(pos.south(2));
    }

    private static boolean needsStaging(Level level, BlockPos pos,
        BlockState next) {
        return loaded(level, pos).size() != 6
            || next.hasAnalogOutputSignal() && comparatorEdge(level, pos);
    }

    static boolean set(Level level, BlockPos pos, BlockState next) {
        return set(level, pos, next, Block.UPDATE_ALL);
    }

    private record ControllerWrite(Level level, BlockPos pos,
        BlockState state) {
    }
    private static final ThreadLocal<ControllerWrite> WRITING = new ThreadLocal<>();

    static boolean placingController(Level level, BlockPos pos,
        BlockState state) {
        var write = WRITING.get();
        return write != null && write.level == level && write.pos.equals(pos)
            && write.state == state;
    }

    static boolean placeController(Level level, BlockPos pos, BlockState next) {
        int flags = Block.UPDATE_ALL | Block.UPDATE_IMMEDIATE;
        if (level.isClientSide
            || !(next.getBlock() instanceof DefinedMachineBlock block)
            || block.extensions.isEmpty())
            return set(level, pos, next, flags);
        // Captured placements receive onPlace after the item call returns.
        // Even an empty plan must suppress the direct-world fallback.
        if (level.captureBlockSnapshots) {
            if (!set(level, pos, next, flags))
                return false;
            if (level.getBlockEntity(pos) instanceof DefinedMachineEntity host)
                host.requests.plannedFootprint = true;
            return true;
        }
        // Otherwise onPlace runs inside set, before we can mark the host.
        // Neighbour callbacks may place other controllers synchronously.
        var previous = WRITING.get();
        WRITING.set(new ControllerWrite(level, pos.immutable(), next));
        try {
            return set(level, pos, next, flags);
        } finally {
            if (previous == null)
                WRITING.remove();
            else
                WRITING.set(previous);
        }
    }

    private static boolean set(Level level, BlockPos pos, BlockState next,
        int flags) {
        if (!level.hasChunkAt(pos))
            return false;
        if (!needsStaging(level, pos, next))
            return level.setBlock(pos, next, flags);
        var old = level.getBlockState(pos);
        if (!level.setBlock(pos, next, STAGED))
            return false;
        if (!level.captureBlockSnapshots)
            changed(level, pos, old, next);
        else {
            // A veto must restore the footprint without notifying neighbours.
            var origin = next.getBlock() instanceof MachineExtensionBlock part
                ? part.controllerPos(next, pos)
                : pos;
            if (level.hasChunkAt(origin) && level
                .getBlockEntity(origin) instanceof DefinedMachineEntity owner)
                owner.afterPlacement(() -> changed(level, pos, old, next));
        }
        return true;
    }

    static boolean remove(Level level, BlockPos pos) {
        return level.hasChunkAt(pos)
            && set(level, pos, level.getFluidState(pos).createLegacyBlock());
    }

    /**
     * Publish a captured package cell only after the entire placement succeeds.
     */
    static void publish(Level level, BlockPos pos, BlockState old,
        BlockState next, int flags) {
        boolean edge = needsStaging(level, pos, next);
        level.markAndNotifyBlock(pos, level.getChunkAt(pos), old, next,
            edge ? STAGED : flags, Block.UPDATE_LIMIT);
        if (edge)
            changed(level, pos, old, next);
    }

    /** Staged writes notify with the old block and propagate the new shape. */
    static void changed(Level level, BlockPos pos, BlockState old,
        BlockState next) {
        if (!level.hasChunkAt(pos) || level.getBlockState(pos) != next)
            return;
        var sides = loaded(level, pos);
        notify(level, pos, old.getBlock(), next, sides);
        if (next.hasAnalogOutputSignal())
            updateComparators(level, pos, next.getBlock(), sides);
        old.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_NEIGHBORS);
        shapes(level, pos, next, sides, Block.UPDATE_NEIGHBORS,
            Block.UPDATE_LIMIT - 1);
        next.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_NEIGHBORS);
    }

    /**
     * Sample indirect power through a conductor without loading its neighbours.
     */
    public static int signal(Level level, BlockPos pos, Direction direction) {
        if (!level.hasChunkAt(pos))
            return 0;
        int x = pos.getX() & 15;
        int z = pos.getZ() & 15;
        if (x != 0 && x != 15 && z != 0 && z != 15)
            return level.getSignal(pos, direction);
        var state = level.getBlockState(pos);
        int signal = state.getSignal(level, pos, direction);
        if (state.shouldCheckWeakPower(level, pos, direction)) {
            for (var side : Direction.values()) {
                if (signal >= 15)
                    break;
                var target = pos.relative(side);
                if (level.hasChunkAt(target))
                    signal = Math.max(signal,
                        level.getDirectSignal(target, side));
            }
        }
        return signal;
    }

    public static void updateComparators(Level level, BlockPos pos,
        Block source) {
        if (comparatorEdge(level, pos))
            updateComparators(level, pos, source, loaded(level, pos));
        else
            level.updateNeighbourForOutputSignal(pos, source);
    }

    private static void updateComparators(Level level, BlockPos pos,
        Block source, EnumSet<Direction> sides) {
        for (var side : sides) {
            var adjacent = pos.relative(side);
            var state = level.getBlockState(adjacent);
            state.onNeighborChange(level, adjacent, pos);
            var beyond = adjacent.relative(side);
            if (state.isRedstoneConductor(level, adjacent)
                && level.hasChunkAt(beyond)) {
                var target = level.getBlockState(beyond);
                if (target.getWeakChanges(level, beyond))
                    level.neighborChanged(target, beyond, source, pos, false);
            }
        }
    }

    static void refresh(Level level, BlockPos pos, BlockState state) {
        updateOutputs(level, pos, state, true);
    }

    /** Update wire geometry only when a connection changed. */
    public static void updateOutputs(Level level, BlockPos pos,
        BlockState state, boolean connectionsChanged) {
        var sides = loaded(level, pos);
        if (connectionsChanged)
            shapes(level, pos, state, sides, Block.UPDATE_ALL,
                Block.UPDATE_LIMIT);
        notify(level, pos, state.getBlock(), state, sides);
    }

    private static void shapes(Level level, BlockPos pos, BlockState state,
        EnumSet<Direction> sides, int flags, int limit) {
        if (sides.size() == 6) {
            state.updateNeighbourShapes(level, pos, flags, limit);
            return;
        }
        for (var side : List.of(Direction.WEST, Direction.EAST, Direction.NORTH,
            Direction.SOUTH, Direction.DOWN, Direction.UP))
            if (sides.contains(side))
                level.neighborShapeChanged(side.getOpposite(), state,
                    pos.relative(side), pos, flags, limit);
    }

    private static void notify(Level level, BlockPos pos, Block source,
        BlockState state, EnumSet<Direction> sides) {
        if (sides.size() == 6) {
            level.updateNeighborsAt(pos, source);
            return;
        }
        if (EventHooks.onNeighborNotify(level, pos, state, sides.clone(), false)
            .isCanceled())
            return;
        for (var side : NeighborUpdater.UPDATE_ORDER)
            if (sides.contains(side))
                level.neighborChanged(pos.relative(side), source, pos);
    }
}
