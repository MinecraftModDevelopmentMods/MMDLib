package zone.moddev.mc.lib.machine.neoforge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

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

    record Part(MachineExtension spec, BlockPos pos, BlockState state,
        VoxelShape plannedShape) {
        // The world may still have the old facing, no controller, or a staged
        // controller whose saved inputs have not been restored yet.
        Part forOwner(DefinedMachineEntity owner) {
            if (!spec.collision() || spec.appearance().shapes().isEmpty())
                return this;
            return new Part(spec, pos, state, owner.extensionShape(spec,
                state.getValue(BlockStateProperties.FACING)));
        }

        boolean unobstructed(Level level) {
            if (plannedShape == null)
                return level.isUnobstructed(state, pos,
                    CollisionContext.empty());
            return level.isUnobstructed(null,
                plannedShape.move(pos.getX(), pos.getY(), pos.getZ()));
        }

        boolean present(Level level) {
            return level.hasChunkAt(pos) && level.getBlockState(pos) == state;
        }
        boolean clear(Level level) {
            return !level.isOutsideBuildHeight(pos)
                && level.getWorldBorder().isWithinBounds(pos)
                && level.hasChunkAt(pos) && level.isEmptyBlock(pos)
                && unobstructed(level);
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
                child.oriented(facing), null));
        }
        return result;
    }

    static boolean needsPreview(DefinedMachineBlock block) {
        return block.hasDynamicShape()
            || block.extensions.stream().anyMatch(e -> e.when() != null
                || e.collision() && !e.appearance().shapes().isEmpty());
    }

    static boolean controllerClear(Level level, DefinedMachineEntity preview) {
        var pos = preview.getBlockPos();
        return level.isUnobstructed(null, preview.shape(preview.facing())
            .move(pos.getX(), pos.getY(), pos.getZ()));
    }

    static List<Part> placement(BlockPlaceContext context, BlockState state) {
        var origin = context.getClickedPos();
        var level = context.getLevel();
        if (!(state.getBlock() instanceof DefinedMachineBlock block)
            || !needsPreview(block))
            return placement(level, parts(state, origin), context.getPlayer());
        // Schema defaults are placeholders. Real capacity, initial slots and
        // processor values only exist on an initialized machine.
        var preview = (DefinedMachineEntity) block.newBlockEntity(origin,
            state);
        try {
            applyPlacementData(context, preview);
            if (block.hasDynamicShape() && !controllerClear(level, preview))
                return null;
            var planned = requested(state, origin, preview).stream()
                .map(p -> p.forOwner(preview)).toList();
            return placement(level, planned, context.getPlayer());
        } finally {
            preview.setRemoved();
        }
    }

    private static void applyPlacementData(BlockPlaceContext context,
        DefinedMachineEntity preview) {
        // Mirror BlockItem's server-side custom data merge and permissions,
        // then its implicit components, before DefinedMachineItem restores
        // portable contents. The preview stays detached from the world.
        var level = context.getLevel();
        var stack = context.getItemInHand();
        var data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        var player = context.getPlayer();
        if (data != null && !data.isEmpty() && level.getServer() != null
            && (!preview.onlyOpCanSetNbt()
                || player != null && player.canUseGameMasterBlocks()))
            data.loadInto(preview, level.registryAccess());
        preview.applyComponentsFromItemStack(stack);
        var portable = preview.portable();
        if (portable != null)
            portable.placed(stack.copy());
    }

    // Each ungrouped part is its own placement transaction.
    private static java.util.Collection<List<Part>> batches(List<Part> parts) {
        var batches = new LinkedHashMap<String, List<Part>>();
        for (var part : parts) {
            var group = part.spec.atomicGroup();
            var key = group == null
                ? "part:" + part.spec.id()
                : "group:" + group;
            batches.computeIfAbsent(key, ignored -> new ArrayList<>())
                .add(part);
        }
        return batches.values();
    }

    private static boolean required(List<Part> batch) {
        return batch.stream().anyMatch(p -> p.spec.requiredForPlacement());
    }

    private static void clearOwned(Level level, List<Part> parts) {
        for (var part : parts)
            if (part.present(level))
                MachineNeighbours.remove(level, part.pos);
    }

    private static boolean installBatch(Level level, BlockPos origin,
        BlockState state, List<Part> batch, List<Part> placed) {
        for (var part : batch)
            if (!part.present(level) && !part.clear(level))
                return false;
        int start = placed.size();
        boolean complete = false;
        try {
            for (var part : batch) {
                if (part.present(level))
                    continue;
                if (level.getBlockState(origin) != state || !part.clear(level)
                    || !MachineNeighbours.set(level, part.pos, part.state))
                    return false;
                placed.add(part);
            }
            complete = level.getBlockState(origin) == state
                && batch.stream().allMatch(p -> p.present(level));
            return complete;
        } finally {
            if (!complete) {
                var added = placed.subList(start, placed.size());
                clearOwned(level, added);
                added.clear();
            }
        }
    }

    static List<Part> requested(BlockState state, BlockPos pos,
        DefinedMachineEntity host) {
        return parts(state, pos).stream()
            .filter(p -> host.requests.active(p.spec)).toList();
    }

    // The installed marker alone cannot distinguish an intact part from
    // one broken during this activation. Inspect the old cells before moving.
    static Set<String> broken(DefinedMachineEntity host) {
        return broken(host, host.getBlockState(), host.getBlockPos());
    }

    private static Set<String> broken(DefinedMachineEntity host,
        BlockState state, BlockPos origin) {
        var missing = new java.util.HashSet<String>();
        for (var part : parts(state, origin))
            if (!host.requests.shouldInstall(part.spec)
                && host.requests.active(part.spec)
                && !part.present(host.getLevel()))
                missing.add(part.spec.id());
        return missing;
    }

    static List<Part> moving(BlockState state, BlockPos pos,
        DefinedMachineEntity host, Set<String> broken) {
        var active = requested(state, pos, host);
        if (broken.isEmpty())
            return active;
        return batches(active).stream()
            .filter(batch -> batch.stream()
                .noneMatch(p -> broken.contains(p.spec.id())
                    && !host.requests.shouldInstall(p.spec)))
            .flatMap(List::stream).toList();
    }

    // A null plan means that placement is denied. Omit unavailable optional
    // groups.
    static List<Part> placement(Level level, List<Part> requested,
        Player player) {
        var selected = new ArrayList<Part>();
        for (var batch : batches(requested)) {
            if (batch.stream().anyMatch(p -> !p.clear(level))) {
                if (required(batch))
                    return null;
                continue;
            }
            if (player != null && batch.stream()
                .anyMatch(p -> !level.mayInteract(player, p.pos)))
                return null;
            selected.addAll(batch);
        }
        return selected;
    }

    static boolean install(Level level, BlockPos origin, BlockState state,
        List<Part> footprint) {
        if (level.isClientSide || level.restoringBlockSnapshots)
            return true;
        if (footprint.isEmpty())
            return true;
        var placed = new ArrayList<Part>();
        boolean success = false;
        try {
            for (var batch : batches(footprint))
                if (!installBatch(level, origin, state, batch, placed)
                    && required(batch))
                    return false;
            success = level.getBlockState(origin) == state
                && footprint.stream().allMatch(
                    p -> !p.spec.requiredForPlacement() || p.present(level));
            if (success && level
                .getBlockEntity(origin) instanceof DefinedMachineEntity host)
                for (var part : placed)
                    host.requests.mark(part.spec, true);
            return success;
        } finally {
            if (!success)
                clearOwned(level, placed);
        }
    }

    static boolean editable(Level level, BlockState state, BlockPos origin,
        Player player) {
        for (var part : parts(state, origin)) {
            if (!level.hasChunkAt(part.pos)) {
                if (level
                    .getBlockEntity(origin) instanceof DefinedMachineEntity host
                    && !host.requests.active(part.spec))
                    continue;
                return false;
            }
            if (part.present(level) && player != null
                && !level.mayInteract(player, part.pos))
                return false;
        }
        return true;
    }

    static boolean rotate(Level level, BlockPos origin, BlockState before,
        BlockState after, ServerPlayer player) {
        // The controller can occupy different space even with no extensions.
        if (!level.isUnobstructed(after, origin, CollisionContext.empty()))
            return false;
        var old = parts(before, origin);
        if (old.isEmpty())
            return MachineNeighbours.set(level, origin, after);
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
        if (!(level
            .getBlockEntity(origin) instanceof DefinedMachineEntity host))
            return false;
        var moving = moving(after, origin, host, broken(host));
        for (var batch : batches(moving)) {
            boolean available = true;
            for (var part : batch) {
                var pos = part.pos;
                if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos)
                    || !level.getWorldBorder().isWithinBounds(pos)
                    || !original.containsKey(pos) && !level.isEmptyBlock(pos)
                    || !part.present(level)
                        && !part.forOwner(host).unobstructed(level)) {
                    available = false;
                    break;
                }
                if (player != null && !level.mayInteract(player, pos))
                    return false;
            }
            if (!available) {
                if (required(batch))
                    return false;
                continue;
            }
            for (var part : batch) {
                original.putIfAbsent(part.pos, level.getBlockState(part.pos));
                next.put(part.pos, part.state);
            }
        }
        next.entrySet().removeIf(e -> original.get(e.getKey()) == e.getValue());
        var snapshots = new ArrayList<BlockSnapshot>();
        var applied = new ArrayList<BlockPos>();
        // Temporary gaps must not detach torches or other supported blocks
        // before the placement event accepts the entire rotation.
        int staging = MachineNeighbours.STAGED;
        boolean committed = false;
        try {
            for (var pos : next.keySet()) {
                if (level.getBlockState(pos) != original.get(pos))
                    return false;
                snapshots
                    .add(BlockSnapshot.create(level.dimension(), level, pos));
                if (!level.setBlock(pos, next.get(pos), staging))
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
            committed = MachineNeighbours.set(level, origin, after);
            if (committed) {
                recordMove(level, host, moving);
                for (var pos : applied)
                    MachineNeighbours.changed(level, pos, original.get(pos),
                        next.get(pos));
                host.requests.schedule();
            }
            return committed;
        } finally {
            if (!committed)
                for (var pos : applied.reversed())
                    if (level.getBlockState(pos) == next.get(pos))
                        level.setBlock(pos, original.get(pos), staging);
        }
    }

    // Only eligible parts participate. A skipped target is a withdrawal,
    // whereas a part already broken before the move stays broken.
    static void recordMove(Level level, DefinedMachineEntity host,
        List<Part> moving) {
        for (var part : moving)
            if (part.present(level))
                host.requests.mark(part.spec, true);
            else
                host.requests.retract(part.spec);
    }

    // A direct block-state rotation bypasses the wrench transaction. Its new
    // state is already in the chunk, but the entity can still have the old one.
    static void reorient(Level level, BlockPos origin, BlockState before,
        BlockState after) {
        if (level.isClientSide || level.restoringBlockSnapshots)
            return;
        var next = parts(after, origin);
        var moved = parts(before, origin).stream()
            .filter(p -> !next.contains(p) && p.present(level)).toList();
        // Wrench rotations have already replaced the old parts.
        var missing = !moved.isEmpty() && level
            .getBlockEntity(origin) instanceof DefinedMachineEntity owner
                ? broken(owner, before, origin)
                : Set.<String>of();
        clearOwned(level, moved);
        if (!moved.isEmpty() && level
            .getBlockEntity(origin) instanceof DefinedMachineEntity host) {
            for (var batch : batches(next)) {
                if (level.getBlockState(origin) != after)
                    return;
                if (host.requests.active(batch.getFirst().spec)
                    && batch.stream()
                        .noneMatch(p -> missing.contains(p.spec.id()))
                    && batch.stream().anyMatch(p -> moved.stream()
                        .anyMatch(old -> old.spec == p.spec))) {
                    installBatch(level, origin, after,
                        batch.stream().map(p -> p.forOwner(host)).toList(),
                        new ArrayList<>());
                    recordMove(level, host, batch);
                }
            }
        }
        level.scheduleTick(origin, after.getBlock(), 1);
    }

    static void remove(Level level, BlockPos origin, BlockState state) {
        if (level.isClientSide || level.restoringBlockSnapshots)
            return;
        clearOwned(level, parts(state, origin));
    }

    static void repair(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide || level.restoringBlockSnapshots
            || level.captureBlockSnapshots)
            return;
        if (!(level.getBlockEntity(pos) instanceof DefinedMachineEntity host))
            return;
        for (var batch : batches(parts(state, pos))) {
            if (level.getBlockState(pos) != state)
                return;
            var requests = host.requests;
            boolean unloaded = batch.stream()
                .anyMatch(p -> !level.hasChunkAt(p.pos));
            if (unloaded)
                requests.retryLater();
            // End the activation even when some cells must be cleared later.
            // clearOwned only touches loaded members of this group.
            if (!requests.active(batch.getFirst().spec)) {
                clearOwned(level, batch);
                batch.forEach(p -> requests.mark(p.spec, false));
                continue;
            }
            if (unloaded) {
                // Missing chunks alone say nothing about the health of the
                // group. A known gap, however, makes atomic repair impossible
                // until all members are loaded again.
                if (batch.stream().anyMatch(
                    p -> level.hasChunkAt(p.pos) && !p.present(level)))
                    retractOwned(level, batch, requests);
                continue;
            }
            if (!batch.stream().allMatch(p -> p.present(level))) {
                boolean attempt = batch.stream().allMatch(
                    p -> p.present(level) || requests.shouldInstall(p.spec));
                if (!attempt || !installBatch(level, pos, state, batch,
                    new ArrayList<>())) {
                    // A broken group must never leave a partial structure
                    // behind.
                    retractOwned(level, batch, requests);
                    // A non-repairing part still reports changes between
                    // missing, obstructed and blocked, even far from the owner.
                    requests.retryLater();
                    continue;
                }
            }
            batch.forEach(p -> requests.mark(p.spec, true));
        }
    }

    private static void retractOwned(Level level, List<Part> batch,
        ExtensionRequests requests) {
        for (var part : batch)
            if (part.present(level))
                requests.retract(part.spec);
        clearOwned(level, batch);
    }
}
