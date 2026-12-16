package zone.moddev.mc.lib.machine.neoforge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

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

    static boolean fits(Level level, BlockPos origin, BlockState state,
        Player player) {
        for (var part : parts(state, origin)) {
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
        var footprint = parts(state, origin);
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
        for (var part : parts(state, pos)) {
            if (!part.spec.autoRepair() || part.present(level))
                continue;
            if (level.getBlockState(pos) != state)
                return;
            if (!part.clear(level)
                || !level.setBlock(part.pos, part.state, Block.UPDATE_ALL))
                level.scheduleTick(pos, state.getBlock(), 20);
        }
    }
}
