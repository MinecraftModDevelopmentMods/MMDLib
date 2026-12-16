package zone.moddev.mc.lib.machine.neoforge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

import zone.moddev.mc.lib.machine.definition.MachineExtension;

/**
 * Loaded-only footprint operations. Never replace a foreign block, even during
 * repair.
 */
final class MachineExtensions {
    private MachineExtensions() {
    }

    record Part(MachineExtension spec, BlockPos pos, BlockState state) {
        boolean present(Level level) {
            return level.hasChunkAt(pos) && level.getBlockState(pos) == state;
        }
        boolean clear(Level level) {
            return !level.isOutsideBuildHeight(pos)
                && level.getWorldBorder().isWithinBounds(pos)
                && level.hasChunkAt(pos) && level.isEmptyBlock(pos)
                && level.isUnobstructed(state, pos, CollisionContext.empty());
        }
    }

    static List<Part> parts(BlockState state, BlockPos origin) {
        if (!(state.getBlock() instanceof DefinedMachineBlock block)
            || block.extensions.isEmpty())
            return List.of();
        var facing = state.getValue(block.facingProperty());
        var result = new ArrayList<Part>();
        for (var spec : block.extensions) {
            var child = (MachineExtensionBlock) BuiltInRegistries.BLOCK
                .get(spec.block());
            result.add(new Part(spec, origin.offset(spec.offset(facing)),
                child.oriented(facing)));
        }
        return result;
    }

    static List<Part> initial(BlockState state, BlockPos origin) {
        var all = parts(state, origin);
        if (all.isEmpty())
            return all;
        var inactive = ((DefinedMachineBlock) state
            .getBlock()).initiallyInactive;
        return inactive.isEmpty()
            ? all
            : all.stream().filter(p -> !inactive.contains(p.spec.id()))
                .toList();
    }

    static boolean fits(Level level, BlockPos origin, BlockState state,
        Player player) {
        for (var part : initial(state, origin)) {
            if (!part.clear(level)) {
                if (part.spec.requiredForPlacement())
                    return false;
                continue;
            }
            if (player != null && !level.mayInteract(player, part.pos))
                return false;
        }
        return true;
    }

    static boolean install(Level level, BlockPos origin, BlockState state) {
        if (level.isClientSide || level.restoringBlockSnapshots)
            return true;
        var footprint = initial(state, origin);
        if (footprint.isEmpty())
            return true;
        var placed = new ArrayList<Part>();
        boolean success = false;
        try {
            for (var part : footprint) {
                if (part.present(level))
                    continue;
                if (level.getBlockState(origin) != state)
                    return false;
                if (part.clear(level)
                    && level.setBlock(part.pos, part.state, Block.UPDATE_ALL)) {
                    placed.add(part);
                } else if (part.spec.requiredForPlacement())
                    return false;
            }
            success = level.getBlockState(origin) == state
                && footprint.stream().allMatch(
                    p -> !p.spec.requiredForPlacement() || p.present(level));
            return success;
        } finally {
            if (!success)
                for (var part : placed)
                    if (part.present(level))
                        level.removeBlock(part.pos, false);
        }
    }

    static boolean editable(Level level, BlockState state, BlockPos origin,
        Player player) {
        for (var part : parts(state, origin)) {
            if (!level.hasChunkAt(part.pos))
                return false;
            if (part.present(level) && player != null
                && !level.mayInteract(player, part.pos))
                return false;
        }
        return true;
    }

    static boolean rotate(Level level, BlockPos origin, BlockState before,
        BlockState after, ServerPlayer player) {
        var old = parts(before, origin);
        if (old.isEmpty())
            return level.setBlock(origin, after, Block.UPDATE_ALL);
        if (!editable(level, before, origin, player)
            || level.restoringBlockSnapshots || level.captureBlockSnapshots)
            return false;
        var original = new LinkedHashMap<BlockPos, BlockState>();
        var next = new LinkedHashMap<BlockPos, BlockState>();
        for (var part : old)
            if (part.present(level)) {
                original.put(part.pos, part.state);
                next.put(part.pos, Blocks.AIR.defaultBlockState());
            }
        for (var part : parts(after, origin)) {
            var pos = part.pos;
            if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos)
                || !level.getWorldBorder().isWithinBounds(pos)
                || player != null && !level.mayInteract(player, pos))
                return false;
            if (!original.containsKey(pos) && !level.isEmptyBlock(pos)) {
                if (part.spec.requiredForPlacement())
                    return false;
                continue;
            }
            if (!part.present(level) && !level.isUnobstructed(part.state, pos,
                CollisionContext.empty()))
                return false;
            original.putIfAbsent(pos, level.getBlockState(pos));
            next.put(pos, part.state);
        }
        next.entrySet().removeIf(e -> original.get(e.getKey()) == e.getValue());
        var snapshots = new ArrayList<BlockSnapshot>();
        var applied = new ArrayList<BlockPos>();
        boolean committed = false;
        try {
            for (var pos : next.keySet()) {
                if (level.getBlockState(pos) != original.get(pos))
                    return false;
                snapshots
                    .add(BlockSnapshot.create(level.dimension(), level, pos));
                if (!level.setBlock(pos, next.get(pos), Block.UPDATE_CLIENTS))
                    return false;
                applied.add(pos);
            }
            if (player != null && !snapshots.isEmpty() && EventHooks
                .onMultiBlockPlace(player, snapshots, Direction.UP))
                return false;
            if (level.getBlockState(origin) != before
                || next.entrySet().stream().anyMatch(
                    e -> level.getBlockState(e.getKey()) != e.getValue()))
                return false;
            committed = level.setBlock(origin, after, Block.UPDATE_ALL);
            if (committed)
                for (var pos : applied)
                    level.updateNeighborsAt(pos, next.get(pos).getBlock());
            return committed;
        } finally {
            if (!committed)
                for (var pos : applied.reversed())
                    if (level.getBlockState(pos) == next.get(pos))
                        level.setBlock(pos, original.get(pos),
                            Block.UPDATE_ALL);
        }
    }

    static void remove(Level level, BlockPos origin, BlockState state) {
        if (level.isClientSide || level.restoringBlockSnapshots)
            return;
        for (var part : parts(state, origin))
            if (part.present(level))
                level.removeBlock(part.pos, false);
    }

    static void repair(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide || level.restoringBlockSnapshots
            || level.captureBlockSnapshots)
            return;
        if (!(level.getBlockEntity(pos) instanceof DefinedMachineEntity host))
            return;
        for (var part : parts(state, pos)) {
            if (level.getBlockState(pos) != state)
                return;
            if (!level.hasChunkAt(part.pos)) {
                host.requests.retryLater();
                continue;
            }
            if (!host.requests.active(part.spec)) {
                if (part.present(level))
                    level.removeBlock(part.pos, false);
                host.requests.mark(part.spec, false);
                continue;
            }
            if (part.present(level)) {
                host.requests.mark(part.spec, true);
                continue;
            }
            if (!host.requests.shouldInstall(part.spec))
                continue;
            if (!part.clear(level)
                || !level.setBlock(part.pos, part.state, Block.UPDATE_ALL))
                host.requests.retryLater();
            else
                host.requests.mark(part.spec, true);
        }
    }
}
