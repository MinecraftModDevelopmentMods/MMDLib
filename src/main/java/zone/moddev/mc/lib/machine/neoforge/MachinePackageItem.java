package zone.moddev.mc.lib.machine.neoforge;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;

import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/**
 * One detached machine save. The package has its own identity so ordinary
 * machine recipes and portable interactions do not match it.
 */
public final class MachinePackageItem extends Item {
    MachinePackageItem() {
        super(new Properties().stacksTo(1));
    }
    @Override
    public boolean canFitInsideContainerItems(ItemStack stack) {
        return false;
    }

    static ItemStack pack(BaseMachine machine,
        HolderLookup.Provider registries) {
        if (machine.multiblock() != null || machine.isRemoved()
            || machine.onlyOpCanSetNbt())
            return ItemStack.EMPTY;
        var state = machine.getBlockState();
        if (!(state.getBlock().asItem() instanceof BlockItem item)
            || item.getBlock() != state.getBlock())
            return ItemStack.EMPTY;
        var packageStack = new ItemStack(
            BuiltInRegistries.ITEM.get(MachineContent.PACKAGE));
        var payload = new CompoundTag();
        payload.put("state", NbtUtils.writeBlockState(state));
        payload.put("machine", machine.saveWithoutMetadata(registries).copy());
        if (machine instanceof DefinedMachineEntity defined) {
            var broken = new CompoundTag();
            for (var id : MachineExtensions.broken(defined))
                broken.putBoolean(id, true);
            if (!broken.isEmpty())
                payload.put("broken_extensions", broken);
        }
        // Avoid producing an item that cannot be sent through vanilla's bounded
        // NBT reader.
        if (!fitsDepth(payload, Tag.MAX_DEPTH - 32)
            || payload.sizeInBytes() > 1_000_000)
            return ItemStack.EMPTY;
        BlockItem.setBlockEntityData(packageStack, machine.getType(), payload);
        return packageStack;
    }

    // Leave room for the item components, inventory and player/chunk save
    // wrappers.
    // Only compounds and lists consume reader depth, even inside another
    // package.
    private static boolean fitsDepth(Tag tag, int remaining) {
        if (tag instanceof CompoundTag compound) {
            if (remaining <= 0)
                return false;
            for (var key : compound.getAllKeys())
                if (!fitsDepth(compound.get(key), remaining - 1))
                    return false;
        } else if (tag instanceof ListTag list) {
            if (remaining <= 0)
                return false;
            for (var entry : list)
                if (!fitsDepth(entry, remaining - 1))
                    return false;
        }
        return true;
    }

    private static CompoundTag payload(ItemStack stack) {
        return stack
            .getOrDefault(DataComponents.BLOCK_ENTITY_DATA, CustomData.EMPTY)
            .copyTag();
    }
    @Override
    public Component getName(ItemStack stack) {
        var id = ResourceLocation
            .tryParse(payload(stack).getCompound("state").getString("Name"));
        return id == null
            ? super.getName(stack)
            : Component.translatable("item.mmdlib.machine_package.named",
                BuiltInRegistries.BLOCK.get(id).getName());
    }

    @Override
    public InteractionResult useOn(UseOnContext use) {
        if (!use.getLevel().hasChunkAt(use.getClickedPos()))
            return InteractionResult.FAIL;
        var context = new BlockPlaceContext(use);
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var stack = context.getItemInHand();
        if (stack.getCount() != 1
            || !MachineNeighbours.placementLoaded(context, true)
            || level.isOutsideBuildHeight(pos)
            || !level.getWorldBorder().isWithinBounds(pos)
            || !context.canPlace() || level.getBlockEntity(pos) != null)
            return InteractionResult.FAIL;
        var data = payload(stack);
        if (!data.contains("machine", Tag.TAG_COMPOUND)
            || !data.contains("state", Tag.TAG_COMPOUND))
            return InteractionResult.FAIL;
        var state = NbtUtils.readBlockState(
            level.registryAccess().lookupOrThrow(Registries.BLOCK),
            data.getCompound("state"));
        var block = state.getBlock();
        // Without its host a shaped controller falls back to a full cube.
        // Resolve its saved inputs on the server before testing collision.
        boolean shaped = block instanceof DefinedMachineBlock
            && block.hasDynamicShape();
        if (state.isAir() || !block.isEnabled(level.enabledFeatures())
            || !shaped
                && (!(block instanceof DefinedMachineBlock defined)
                    || defined.extensions.isEmpty())
                && block.getStateForPlacement(context) == null
            || !state.canSurvive(level, pos) || !shaped
                && !level.isUnobstructed(state, pos, CollisionContext.empty()))
            return InteractionResult.FAIL;
        if (level.isClientSide())
            return InteractionResult.SUCCESS;
        if (!(use.getPlayer() instanceof ServerPlayer player)
            || player.isSpectator() || !player.mayBuild()
            || !level.mayInteract(player, pos)
            || !player.mayUseItemAt(pos, context.getClickedFace(), stack)
            || level.restoringBlockSnapshots)
            return InteractionResult.FAIL;
        var type = ResourceLocation.tryParse(data.getString("id"));
        if (type == null || !BuiltInRegistries.BLOCK_ENTITY_TYPE
            .getOptional(type).filter(t -> t.isValid(state)).isPresent())
            return InteractionResult.FAIL;
        var broken = data.getCompound("broken_extensions").getAllKeys();
        var requested = MachineExtensions.parts(state, pos);
        var planned = requested;
        if (block instanceof DefinedMachineBlock machineBlock
            && (!broken.isEmpty()
                || MachineExtensions.needsPreview(machineBlock))) {
            // Validate against detached saved inputs. Never expose the
            // inventory
            // in the world before the placement event has accepted all cells.
            if (!(machineBlock.newBlockEntity(pos,
                state) instanceof DefinedMachineEntity preview)
                || preview.onlyOpCanSetNbt() || preview.multiblock() != null)
                return InteractionResult.FAIL;
            try {
                preview.loadWithComponents(data.getCompound("machine").copy(),
                    level.registryAccess());
                if (shaped
                    && !MachineExtensions.controllerClear(level, preview))
                    return InteractionResult.FAIL;
                requested = MachineExtensions.moving(state, pos, preview,
                    broken);
                planned = requested.stream().map(p -> p.forOwner(preview))
                    .toList();
            } catch (RuntimeException failure) {
                com.mojang.logging.LogUtils.getLogger()
                    .warn("Could not inspect packaged {}", type, failure);
                return InteractionResult.FAIL;
            } finally {
                preview.setRemoved();
            }
        }
        var footprint = MachineExtensions.placement(level, planned, player);
        if (footprint == null)
            return InteractionResult.FAIL;
        // Own this placement transaction just like MultiblockPlacement. Only an
        // empty host is exposed
        // to the placement event. A denied or failed restore cannot spill a
        // second copy.
        var snapshots = new java.util.ArrayList<BlockSnapshot>();
        boolean capture = level.captureBlockSnapshots;
        boolean committed = false;
        BaseMachine host = null;
        try {
            // Isolate this transaction from the outer item-use capture.
            // Neither onPlace nor neighbour physics may run before approval.
            int start = level.capturedBlockSnapshots.size();
            level.captureBlockSnapshots = true;
            try {
                if (!level.setBlock(pos, state, Block.UPDATE_ALL) || !(level
                    .getBlockEntity(pos) instanceof BaseMachine placed))
                    return InteractionResult.FAIL;
                host = placed;
                if (host.multiblock() != null || host.onlyOpCanSetNbt()
                    || !type.equals(BuiltInRegistries.BLOCK_ENTITY_TYPE
                        .getKey(host.getType())))
                    return InteractionResult.FAIL;
                for (var part : footprint)
                    if (!part.clear(level) || !level.setBlock(part.pos(),
                        part.state(), Block.UPDATE_ALL))
                        return InteractionResult.FAIL;
            } finally {
                var staged = level.capturedBlockSnapshots.subList(start,
                    level.capturedBlockSnapshots.size());
                snapshots.addAll(staged);
                staged.clear();
                level.captureBlockSnapshots = false;
            }
            if ((snapshots.size() == 1
                ? EventHooks.onBlockPlace(player, snapshots.getFirst(),
                    context.getClickedFace())
                : EventHooks.onMultiBlockPlace(player, snapshots,
                    context.getClickedFace()))
                || footprint.stream().anyMatch(p -> !p.present(level))
                || level.getBlockState(pos) != state
                || level.getBlockEntity(pos) != host
                || player.getItemInHand(context.getHand()) != stack
                || !state.canSurvive(level, pos))
                return InteractionResult.FAIL;
            try {
                host.loadWithComponents(data.getCompound("machine"),
                    level.registryAccess());
            } catch (RuntimeException failure) {
                com.mojang.logging.LogUtils.getLogger()
                    .warn("Could not unpack {} at {}", type, pos, failure);
                return InteractionResult.FAIL;
            }
            if (shaped
                && !level.isUnobstructed(state, pos, CollisionContext.empty()))
                return InteractionResult.FAIL;
            if (host instanceof DefinedMachineEntity restored
                && !restored.definition.behavior().extensions().isEmpty()) {
                if (!MachineExtensions.moving(state, pos, restored, broken)
                    .equals(requested)
                    || footprint.stream().anyMatch(
                        part -> !part.forOwner(restored).unobstructed(level)))
                    return InteractionResult.FAIL;
                MachineExtensions.recordMove(level, restored, requested);
                restored.requests.restoredFootprint = true;
                restored.requests.schedule();
            }
            host.setChanged();
            if (player.isCreative())
                player.setItemInHand(context.getHand(), ItemStack.EMPTY);
            else
                stack.shrink(1);
            committed = true;
            level.invalidateCapabilities(pos);
            for (var snapshot : snapshots) {
                var cell = snapshot.getPos();
                var current = level.getBlockState(cell);
                current.onPlace(level, cell, snapshot.getState(), false);
                MachineNeighbours.publish(level, cell, snapshot.getState(),
                    current, snapshot.getFlags());
            }
            level.gameEvent(player, GameEvent.BLOCK_PLACE, pos);
            var sound = state.getSoundType(level, pos, player);
            level.playSound(null, pos, sound.getPlaceSound(),
                net.minecraft.sounds.SoundSource.BLOCKS,
                (sound.getVolume() + 1) / 2, sound.getPitch() * .8f);
            return InteractionResult.CONSUME;
        } finally {
            try {
                if (!committed) {
                    level.restoringBlockSnapshots = true;
                    for (var snapshot : snapshots.reversed()) {
                        var cell = snapshot.getPos();
                        if (cell.equals(pos)) {
                            if (host != null
                                && level.getBlockEntity(pos) == host)
                                host.rollbackPackage(snapshot);
                            else if (host == null
                                && level.getBlockState(pos) == state)
                                snapshot.restore(Block.UPDATE_CLIENTS
                                    | Block.UPDATE_KNOWN_SHAPE);
                        } else if (footprint.stream().anyMatch(
                            p -> p.pos().equals(cell) && p.present(level)))
                            snapshot.restore(Block.UPDATE_CLIENTS
                                | Block.UPDATE_KNOWN_SHAPE);
                    }
                }
            } finally {
                level.restoringBlockSnapshots = false;
                level.captureBlockSnapshots = capture;
            }
        }
    }
}
