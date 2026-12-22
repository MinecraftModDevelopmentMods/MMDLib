package zone.moddev.mc.companion.test;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import zone.moddev.mc.lib.MMDLib;
import zone.moddev.mc.lib.machine.feature.PortableData;
import zone.moddev.mc.lib.machine.feature.PortableStoredProcessor;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity.ExtensionStatus;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;
import zone.moddev.mc.lib.machine.neoforge.MachineActor;
import zone.moddev.mc.lib.machine.neoforge.MachineContent;
import zone.moddev.mc.lib.machine.neoforge.WrenchActions;

@GameTestHolder("mmdlib_companion")
@PrefixGameTestTemplate(false)
public final class ConditionalExtensionTests {
    private static DefinedMachineEntity place(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var id = ResourceLocation
            .parse("mmdlib_companion:test/conditional_still");
        h.getLevel().setBlockAndUpdate(pos,
            BuiltInRegistries.BLOCK.get(id).defaultBlockState());
        return (DefinedMachineEntity) h.getLevel().getBlockEntity(pos);
    }

    private static void reconcile(GameTestHelper h,
        DefinedMachineEntity machine) {
        var level = h.getLevel();
        machine.getBlockState().tick(level, machine.getBlockPos(),
            level.random);
    }

    @GameTest(template = "empty")
    public static void unknownExtensionStatusIsSkipped(GameTestHelper h) {
        var host = place(h);
        var registries = h.getLevel().registryAccess();
        var client = (DefinedMachineEntity) host.getType()
            .create(host.getBlockPos(), host.getBlockState());
        var update = host.getUpdateTag(registries);
        var states = new CompoundTag();
        update.getCompound("mmdlib_machine").put("extension_status", states);
        states.putString("sign", ExtensionStatus.PRESENT.name());
        client.loadWithComponents(update, registries);
        states.putString("sign", "FUTURE_STATUS");
        states.putString("vent", ExtensionStatus.BLOCKED.name());
        client.loadWithComponents(update, registries);
        var reported = client.getUpdateTag(registries)
            .getCompound("mmdlib_machine").getCompound("extension_status");
        h.assertTrue(
            reported.getString("sign").equals(ExtensionStatus.PRESENT.name())
                && reported.getString("vent")
                    .equals(ExtensionStatus.BLOCKED.name()),
            "Keep the last known status and apply later valid entries");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unsafePackageDepthLeavesMachineAndContentsInPlace(
        GameTestHelper h) {
        var machine = PortingHooksTests.place(h, "battery_workshop");
        var origin = machine.getBlockPos();
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(origin.west(2)));
        var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        var item = BuiltInRegistries.ITEM.get(MachineContent.PACKAGE);
        var nested = new ItemStack(item);
        // Small payload, close enough to the depth limit that saving it again
        // is unsafe.
        var data = new CompoundTag();
        var child = data;
        for (int i = 0; i < (Tag.MAX_DEPTH - 32) / 2; i++) {
            var list = new ListTag();
            child.put("contents", list);
            child = new CompoundTag();
            list.add(child);
        }
        nested.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
            net.minecraft.world.item.component.CustomData.of(data));
        var storage = machine.items.inventory("left_output");
        storage.setStackInSlot(0, nested);
        h.assertTrue(
            !WrenchActions.pickup(machine, player, wrench)
                && h.getLevel().getBlockEntity(origin) == machine
                && storage.getStackInSlot(0) == nested
                && player.getInventory().countItem(item) == 0,
            "Unsafe nesting must be rejected before ownership changes");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void legacyHandlersCannotDrainAPackage(GameTestHelper h) {
        var level = h.getLevel();
        var machine = PortingHooksTests.place(h, "battery_workshop");
        var origin = machine.getBlockPos();
        machine.items.inventory("left_output").setStackInSlot(0,
            new ItemStack(Items.DIAMOND));
        machine.energy.setStored(200);
        var items = level.getCapability(Capabilities.ItemHandler.BLOCK, origin,
            null);
        var fluids = level.getCapability(Capabilities.FluidHandler.BLOCK,
            origin, null);
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK,
            origin, null);
        var water = new FluidStack(Fluids.WATER, 100);
        h.assertTrue(
            items.extractItem(1, 1, true).is(Items.DIAMOND)
                && energy.extractEnergy(100, true) == 100
                && fluids.fill(water, FluidAction.SIMULATE) == 100,
            "Views are live before pickup");
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(origin.west(2)));
        var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        h.assertTrue(WrenchActions.pickup(machine, player, wrench),
            "Package the workshop");
        h.assertTrue(
            items.extractItem(1, 1, false).isEmpty()
                && energy.extractEnergy(100, false) == 0
                && fluids.fill(water, FluidAction.EXECUTE) == 0,
            "Retained handlers are inert");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cancelledUnpackPreservesTallGrass(GameTestHelper h) {
        var machine = PortingHooksTests.place(h, "battery_workshop");
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(pos.west(2)));
        var hand = InteractionHand.MAIN_HAND;
        var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
        player.setItemInHand(hand, wrench);
        h.assertTrue(WrenchActions.pickup(machine, player, wrench),
            "Pack machine");
        var bag = player.getInventory();
        var packed = bag.removeItemNoUpdate(bag.findSlotMatchingItem(bag.items
            .stream()
            .filter(
                s -> s.is(BuiltInRegistries.ITEM.get(MachineContent.PACKAGE)))
            .findFirst().orElseThrow()));
        player.setItemInHand(hand, packed);
        level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
        net.minecraft.world.level.block.DoublePlantBlock.placeAt(level,
            Blocks.TALL_GRASS.defaultBlockState(), pos, 3);
        var lower = level.getBlockState(pos);
        var upper = level.getBlockState(pos.above());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos,
            false);
        var seen = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.function.Consumer<BlockEvent.EntityPlaceEvent> veto = event -> {
            if (event.getEntity() == player) {
                seen.set(true);
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            h.assertTrue(
                !packed.useOn(new UseOnContext(player, hand, hit))
                    .consumesAction() && seen.get() && !packed.isEmpty()
                    && level.getBlockState(pos) == lower
                    && level.getBlockState(pos.above()) == upper,
                "A placement veto keeps both halves and the package");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void useProbeDoesNotExecutePickup(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        reconcile(h, machine);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos,
            false);
        var profile = new com.mojang.authlib.GameProfile(
            java.util.UUID.randomUUID(), "WrenchProbe");
        try (var actor = new MachineActor(level, profile, pos.west(),
            new ItemStack(MMDLib.MMD_WRENCH.get()))) {
            h.assertTrue(
                actor.mayInteract(pos) && !actor.allowBlockUse(hit)
                    && level.getBlockEntity(pos) == machine,
                "A probe must never execute pickup");
            net.neoforged.neoforge.common.CommonHooks.onRightClickBlock(
                actor.player(), InteractionHand.MAIN_HAND, pos, hit);
            h.assertTrue(level.isEmptyBlock(pos),
                "A real interaction still executes after the probe");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void breakProbeLeavesControllerIntact(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        machine.energy.setStored(100);
        reconcile(h, machine);
        var target = pos.above();
        var state = level.getBlockState(target);
        h.assertTrue(machine.hasExtension("vent"), "Vent is installed");
        var profile = new com.mojang.authlib.GameProfile(
            java.util.UUID.randomUUID(), "Probe");
        try (var actor = new MachineActor(level, profile, pos.west(),
            ItemStack.EMPTY)) {
            h.assertTrue(
                actor.mayInteract(target) && !actor.allowBreak(target, state),
                "A controller break cannot be approved as a harvest");
        }
        h.assertTrue(
            level.getBlockEntity(pos) == machine
                && level.getBlockState(target) == state
                && machine.energy.stored() == 100,
            "Permission checks must preserve the whole machine");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stackFacingDeterminesRequiredPanel(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var id = ResourceLocation.parse("mmdlib_companion:test/oriented_still");
        var stack = new ItemStack(MachineContent.item(id));
        var item = (BlockItem) stack.getItem();
        var context = new DirectionalPlaceContext(level, pos, Direction.SOUTH,
            stack, Direction.UP);
        var facing = BlockStateProperties.HORIZONTAL_FACING;
        stack.set(DataComponents.BLOCK_STATE,
            BlockItemStateProperties.EMPTY.with(facing, Direction.WEST));
        h.assertTrue(
            !item.place(context).consumesAction() && stack.getCount() == 1
                && level.isEmptyBlock(pos),
            "The item cannot request a forbidden facing");
        stack.set(DataComponents.BLOCK_STATE,
            BlockItemStateProperties.EMPTY.with(facing, Direction.EAST));
        level.setBlockAndUpdate(pos.east(), Blocks.STONE.defaultBlockState());
        h.assertTrue(
            !item.place(context).consumesAction() && stack.getCount() == 1
                && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.north())
                && level.getBlockState(pos.east()).is(Blocks.STONE),
            "A blocked override must leave both footprints untouched");
        level.removeBlock(pos.east(), false);
        level.setBlockAndUpdate(pos.north(), Blocks.STONE.defaultBlockState());
        h.assertTrue(
            item.place(context).consumesAction() && stack.isEmpty()
                && level
                    .getBlockEntity(pos) instanceof DefinedMachineEntity machine
                && machine.facing() == Direction.EAST
                && machine.hasExtension("panel")
                && level.getBlockState(pos.north()).is(Blocks.STONE),
            "Only the final facing needs a clear panel position");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void savedEnergyReservesTheVentBeforePlacement(
        GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var id = ResourceLocation
            .parse("mmdlib_companion:test/conditional_still");
        var item = MachineContent.item(id);
        var stack = new ItemStack(item);
        var saved = new CompoundTag();
        saved.putLong("energy", 100L);
        BlockItem.setBlockEntityData(stack, MachineContent.entityType(id),
            saved);
        var original = stack.copy();
        var context = new DirectionalPlaceContext(level, pos, Direction.DOWN,
            stack, Direction.UP);
        level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
        h.assertTrue(
            !item.place(context).consumesAction()
                && ItemStack.matches(stack, original) && level.isEmptyBlock(pos)
                && level.getBlockState(pos.above()).is(Blocks.STONE)
                && level.isEmptyBlock(pos.above(2))
                && level.isEmptyBlock(pos.north(2)),
            "The blocked vent preserves the saved stack and every footprint cell");
        level.removeBlock(pos.above(), false);
        h.assertTrue(
            item.place(context).consumesAction() && stack.isEmpty()
                && level
                    .getBlockEntity(pos) instanceof DefinedMachineEntity machine
                && machine.energy.stored() == 100
                && machine.hasExtension("vent"),
            "A clear footprint installs the vent immediately and restores energy");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void placementUsesConfiguredCapacity(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var level = h.getLevel();
        var block = BuiltInRegistries.BLOCK.get(
            ResourceLocation.parse("mmdlib_companion:test/conditional_still"));
        var context = new DirectionalPlaceContext(level, pos, Direction.DOWN,
            new ItemStack(block), Direction.UP);
        var panel = pos.north(2);
        level.setBlockAndUpdate(panel, Blocks.STONE.defaultBlockState());
        h.assertTrue(block.getStateForPlacement(context) == null,
            "Capacity requests the fixed panel immediately");
        level.removeBlock(panel, false);
        level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
        h.assertTrue(block.getStateForPlacement(context) != null,
            "An empty buffer does not reserve the vent");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rotationAndUnpackingRespectTheSavedRequest(
        GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(pos.west(2)));
        var hand = InteractionHand.MAIN_HAND;
        var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
        player.setItemInHand(hand, wrench);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.south().above(),
            Blocks.STONE.defaultBlockState());
        h.assertTrue(
            WrenchActions.rotate(machine, player)
                && machine.facing() == Direction.EAST,
            "Inactive mast does not constrain rotation");
        level.removeBlock(pos.south().above(), false);
        machine.energy.setStored(300);
        reconcile(h, machine);
        level.setBlockAndUpdate(pos.west().above(),
            Blocks.STONE.defaultBlockState());
        h.assertTrue(
            !WrenchActions.rotate(machine, player)
                && machine.facing() == Direction.EAST
                && machine.hasExtension("shaft") && machine.hasExtension("cap"),
            "Blocked rotation leaves every original part intact");
        h.assertTrue(
            WrenchActions.pickup(machine, player, wrench)
                && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.south())
                && level.isEmptyBlock(pos.south().above()),
            "Pickup clears the active group");
        var bag = player.getInventory();
        var parcel = BuiltInRegistries.ITEM.get(MachineContent.PACKAGE);
        var slot = bag.findSlotMatchingItem(bag.items.stream()
            .filter(s -> s.is(parcel)).findFirst().orElseThrow());
        var packed = bag.removeItemNoUpdate(slot);
        player.setItemInHand(hand, packed);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos.below()), Direction.UP,
            pos.below(), false);
        level.setBlockAndUpdate(pos.south().above(),
            Blocks.STONE.defaultBlockState());
        h.assertTrue(
            !packed.useOn(new UseOnContext(player, hand, hit)).consumesAction()
                && packed.getCount() == 1 && level.isEmptyBlock(pos)
                && level.isEmptyBlock(pos.south()),
            "Blocked saved mast preserves the package without partial placement");
        level.removeBlock(pos.south().above(), false);
        h.assertTrue(
            packed.useOn(new UseOnContext(player, hand, hit)).consumesAction()
                && player.getItemInHand(hand).isEmpty()
                && level.getBlockEntity(
                    pos) instanceof DefinedMachineEntity restored
                && restored.facing() == Direction.EAST
                && restored.energy.stored() == 300
                && restored.hasExtension("shaft")
                && restored.hasExtension("cap")
                && restored.hasExtension("vent"),
            "Unpack restores exactly the active footprint at the saved facing");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cancelledRotationKeepsAttachedTorch(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        machine.energy.setStored(300);
        reconcile(h, machine);
        var torch = machine.getBlockPos().east(2);
        var state = Blocks.WALL_TORCH.defaultBlockState().setValue(
            net.minecraft.world.level.block.WallTorchBlock.FACING,
            Direction.EAST);
        h.assertTrue(state.canSurvive(level, torch)
            && level.setBlockAndUpdate(torch, state), "Torch on mast");
        var player = h.makeMockServerPlayerInLevel();
        player.setPos(Vec3.atCenterOf(machine.getBlockPos().west(2)));
        java.util.function.Consumer<BlockEvent.EntityMultiPlaceEvent> veto = event -> {
            if (event.getEntity() == player)
                event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            h.assertTrue(
                !WrenchActions.rotate(machine, player)
                    && level.getBlockState(torch) == state
                    && machine.hasExtension("shaft"),
                "Veto keeps the mast and attached torch");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }
        h.assertTrue(
            WrenchActions.rotate(machine, player) && level.isEmptyBlock(torch),
            "Committed rotation updates support");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void externalRotationMovesOwnedParts(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        machine.energy.setStored(300);
        reconcile(h, machine);
        h.assertTrue(
            machine.hasExtension("shaft") && machine.hasExtension("cap"),
            "Initial mast");
        level.setBlockAndUpdate(pos, machine.getBlockState()
            .rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90));
        reconcile(h, machine);
        h.assertTrue(level.isEmptyBlock(pos.east())
            && level.isEmptyBlock(pos.east().above())
            && machine.hasExtension("shaft") && machine.hasExtension("cap")
            && machine.hasExtension("panel") && machine.hasExtension("vent"),
            "Only the new footprint and stationary panel remain");
        level.removeBlock(pos, false);
        h.assertTrue(level.isEmptyBlock(pos.south())
            && level.isEmptyBlock(pos.south().above())
            && level.isEmptyBlock(pos.north(2))
            && level.isEmptyBlock(pos.above()), "No orphan parts");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void deactivationResetsUnloadedGroup(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var id = ResourceLocation.parse("mmdlib_companion:test/remote_still");
        level.setBlockAndUpdate(pos,
            BuiltInRegistries.BLOCK.get(id).defaultBlockState());
        var machine = (DefinedMachineEntity) level.getBlockEntity(pos);
        machine.energy.setStored(100);
        // Restore an installed group with one remote cell unloaded.
        var saved = machine.saveWithoutMetadata(level.registryAccess());
        var installed = new CompoundTag();
        installed.putBoolean("near", true);
        installed.putBoolean("middle", true);
        installed.putBoolean("far", true);
        saved.getCompound("mmdlib_machine").put("installed_extensions",
            installed);
        machine.loadWithComponents(saved, level.registryAccess());
        level.setBlockAndUpdate(pos.above(), BuiltInRegistries.BLOCK
            .get(id.withSuffix("_near")).defaultBlockState());
        level.setBlockAndUpdate(pos.above(2), BuiltInRegistries.BLOCK
            .get(id.withSuffix("_middle")).defaultBlockState());
        reconcile(h, machine);
        h.assertTrue(
            machine.hasExtension("near") && machine.hasExtension("middle")
                && !level.hasChunkAt(pos.east(4096)),
            "An unloaded member alone does not break the group");
        level.setBlockAndUpdate(pos.above(2), Blocks.STONE.defaultBlockState());
        reconcile(h, machine);
        var withdrawn = machine.saveWithoutMetadata(level.registryAccess())
            .getCompound("mmdlib_machine").getCompound("retracted_extensions");
        h.assertTrue(level.isEmptyBlock(pos.above())
            && level.getBlockState(pos.above(2)).is(Blocks.STONE)
            && withdrawn.getBoolean("near") && !withdrawn.getBoolean("middle")
            && !level.hasChunkAt(pos.east(4096)),
            "A broken local member retracts only intact loaded siblings");
        level.setBlockAndUpdate(pos.above(), BuiltInRegistries.BLOCK
            .get(id.withSuffix("_near")).defaultBlockState());
        machine.energy.setStored(0);
        reconcile(h, machine);
        h.assertTrue(level.isEmptyBlock(pos.above()),
            "Loaded sibling retracts immediately");
        machine.energy.setStored(100);
        reconcile(h, machine);
        var metadata = machine.saveWithoutMetadata(level.registryAccess())
            .getCompound("mmdlib_machine");
        h.assertTrue(
            metadata.getCompound("installed_extensions").isEmpty()
                && !level.hasChunkAt(pos.east(4096)),
            "The new activation can retry all members without loading remote chunks");
        h.succeed();
    }

    private static BlockPos easternEdge(GameTestHelper h) {
        var level = h.getLevel();
        var origin = h.absolutePos(BlockPos.ZERO);
        var edge = new BlockPos(origin.getX() | 15,
            level.getMaxBuildHeight() - 6, (origin.getZ() & ~15) + 8);
        for (int i = 0; i < 128 && level.hasChunkAt(edge.east()); i++)
            edge = edge.east(16);
        return edge;
    }

    @GameTest(template = "empty")
    public static void portablePickupChecksTheFootprintBeforeTakingContents(
        GameTestHelper h) {
        var level = h.getLevel();
        var pos = easternEdge(h).below(8);
        h.assertTrue(
            level.hasChunkAt(pos) && !level.hasChunkAt(pos.east())
                && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()),
            "Fixture needs an unloaded eastern neighbour");
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory
            .get(level, new com.mojang.authlib.GameProfile(
                java.util.UUID.randomUUID(), "portable-edge"));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var id = ResourceLocation.parse("mmdlib_companion:test/portable");
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        level.setBlock(pos, MachineContent.block(id).defaultBlockState(),
            flags);
        try {
            var machine = (DefinedMachineEntity) level.getBlockEntity(pos);
            var processor = machine.screenFeatures().findProcessor("portable")
                .orElseThrow();
            var payload = new ItemStack(MachineContent.item(id));
            PortableData.write(payload, "portable", "contents", Codec.INT, 9);
            machine.portable().placed(payload);
            h.assertTrue(
                !processor.invoke(PortableStoredProcessor.PICKUP, player)
                    .accepted()
                    && level.getBlockEntity(pos) == machine
                    && machine.features
                        .condition("$processors.portable.contents > 8")
                    && !level.hasChunkAt(pos.east()),
                "An unloaded active arm must prevent pickup without consuming contents");
            PortableData.write(payload, "portable", "contents", Codec.INT, 7);
            machine.portable().placed(payload);
            h.assertTrue(
                processor.invoke(PortableStoredProcessor.PICKUP, player)
                    .accepted() && level.isEmptyBlock(pos)
                    && !level.hasChunkAt(pos.east())
                    && player.getInventory().items.stream()
                        .anyMatch(stack -> PortableData.read(stack, "portable",
                            "contents", Codec.INT, 0) == 7),
                "Pickup with the arm withdrawn preserves contents and leaves the chunk unloaded");
        } finally {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void standaloneControllerStaysInLoadedChunks(
        GameTestHelper h) {
        var level = h.getLevel();
        var edge = easternEdge(h).below(4);
        h.assertTrue(
            level.hasChunkAt(edge) && !level.hasChunkAt(edge.east())
                && level.isEmptyBlock(edge),
            "Fixture needs an unloaded eastern neighbour");
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var hand = InteractionHand.MAIN_HAND;
        var stack = new ItemStack(MachineContent
            .item(ResourceLocation.parse("mmdlib_companion:test/fluid_still")));
        player.setItemInHand(hand, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(edge), Direction.UP, edge,
            false);
        var sideways = new BlockHitResult(Vec3.atCenterOf(edge), Direction.WEST,
            edge, false);
        try {
            h.assertTrue(
                !stack.useOn(new UseOnContext(player, hand, sideways))
                    .consumesAction() && stack.getCount() == 1
                    && level.isEmptyBlock(edge)
                    && !level.hasChunkAt(edge.east()),
                "A placement event cannot inspect an unloaded support");
            h.assertTrue(
                stack.useOn(new UseOnContext(player, hand, hit))
                    .consumesAction() && !level.hasChunkAt(edge.east()),
                "Captured item placement must stay in loaded chunks");
            var machine = (DefinedMachineEntity) level.getBlockEntity(edge);
            h.assertTrue(
                WrenchActions.rotate(machine) && !level.hasChunkAt(edge.east()),
                "Rotation and dirty marking must stay in loaded chunks");
            var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
            player.setItemInHand(hand, wrench);
            h.assertTrue(WrenchActions.pickup(machine, player, wrench),
                "Package the controller");
            var bag = player.getInventory();
            var parcel = BuiltInRegistries.ITEM.get(MachineContent.PACKAGE);
            var packed = bag
                .removeItemNoUpdate(bag.findSlotMatchingItem(bag.items.stream()
                    .filter(s -> s.is(parcel)).findFirst().orElseThrow()));
            player.setItemInHand(hand, packed);
            h.assertTrue(
                !packed.useOn(new UseOnContext(player, hand, sideways))
                    .consumesAction() && packed.getCount() == 1
                    && level.isEmptyBlock(edge)
                    && !level.hasChunkAt(edge.east()),
                "Unpacking cannot inspect an unloaded support");
            h.assertTrue(
                packed.useOn(new UseOnContext(player, hand, hit))
                    .consumesAction() && !level.hasChunkAt(edge.east()),
                "Unpacking with a loaded support still works at the edge");
        } finally {
            level.setBlock(edge, Blocks.AIR.defaultBlockState(),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void armAtChunkEdgeNeverLoadsItsNeighbour(GameTestHelper h) {
        var level = h.getLevel();
        // The arm sits diagonally east of the controller, at the chunk edge.
        var edge = easternEdge(h);
        var pos = edge.west().north();
        h.assertTrue(
            level.hasChunkAt(pos) && !level.hasChunkAt(edge.east())
                && level.isEmptyBlock(pos),
            "Fixture needs an unloaded eastern neighbour");
        var block = BuiltInRegistries.BLOCK.get(
            ResourceLocation.parse("mmdlib_companion:test/conditional_still"));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        try {
            var machine = (DefinedMachineEntity) level.getBlockEntity(pos);
            machine.energy.setStored(150);
            reconcile(h, machine);
            h.assertTrue(
                machine.hasExtension("base") && machine.hasExtension("tip")
                    && !level.hasChunkAt(edge.east()),
                "Arm installs without loading the next chunk");
            machine.energy.setStored(0);
            reconcile(h, machine);
            h.assertTrue(
                level.isEmptyBlock(edge) && level.isEmptyBlock(edge.above())
                    && !level.hasChunkAt(edge.east()),
                "Arm retracts without loading the next chunk");
            // The mast is directly adjacent. Marking its cap installed used
            // to send a comparator lookup through the solid shaft.
            machine.energy.setStored(300);
            reconcile(h, machine);
            h.assertTrue(
                machine.hasExtension("cap") && level.getBlockState(pos.east())
                    .isRedstoneConductor(level, pos.east())
                    && !level.hasChunkAt(pos.east(2)),
                "Recording the mast checks only loaded comparator targets");
            machine.serverTick();
            h.assertTrue(
                machine.hasExtension("cap") && !level.hasChunkAt(pos.east(2)),
                "Redstone sampling through the mast stays in loaded chunks");
            machine.energy.setStored(0);
            reconcile(h, machine);
            h.assertTrue(
                level.isEmptyBlock(pos.east())
                    && !level.hasChunkAt(pos.east(2)),
                "Storage changes and mast retraction keep the neighbouring chunk unloaded");
        } finally {
            level.removeBlock(pos, false);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void optionalArmWaitsAcrossMoves(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        machine.energy.setStored(150);
        reconcile(h, machine);
        h.assertTrue(machine.hasExtension("tip"), "Initial arm");
        var target = pos.west().south();
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        h.assertTrue(WrenchActions.rotate(machine), "Optional arm can wait");
        checkWaitingArm(h, machine, target);

        target = pos.west().north();
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, machine.getBlockState()
            .rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90));
        checkWaitingArm(h, machine, target);

        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(pos.west(2)));
        var hand = InteractionHand.MAIN_HAND;
        var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
        player.setItemInHand(hand, wrench);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        h.assertTrue(WrenchActions.pickup(machine, player, wrench), "Pickup");
        var bag = player.getInventory();
        var parcel = BuiltInRegistries.ITEM.get(MachineContent.PACKAGE);
        var packed = bag.removeItemNoUpdate(bag.findSlotMatchingItem(bag.items
            .stream().filter(s -> s.is(parcel)).findFirst().orElseThrow()));
        player.setItemInHand(hand, packed);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos.below()), Direction.UP,
            pos.below(), false);
        h.assertTrue(
            packed.useOn(new UseOnContext(player, hand, hit)).consumesAction(),
            "Unpack with a blocked optional arm");
        checkWaitingArm(h, (DefinedMachineEntity) level.getBlockEntity(pos),
            target);
        h.succeed();
    }

    private static void checkWaitingArm(GameTestHelper h,
        DefinedMachineEntity machine, BlockPos target) {
        var level = h.getLevel();
        reconcile(h, machine);
        h.assertTrue(level.getBlockState(target).is(Blocks.STONE)
            && level.isEmptyBlock(target.above())
            && !machine.hasExtension("tip"), "Blocked arm stays withdrawn");
        var saved = machine.saveWithoutMetadata(level.registryAccess());
        machine.loadWithComponents(saved, level.registryAccess());
        level.removeBlock(target, false);
        reconcile(h, machine);
        h.assertTrue(
            machine.hasExtension("base") && machine.hasExtension("tip"),
            "Unblocked arm returns without cycling its condition");
    }

    @GameTest(template = "empty")
    public static void brokenMastStaysMissingAcrossMoves(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(pos.west(2)));
        var hand = InteractionHand.MAIN_HAND;
        var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
        player.setItemInHand(hand, wrench);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        machine.energy.setStored(300);
        reconcile(h, machine);
        h.assertTrue(machine.hasExtension("sign"), "Static part installed");
        level.removeBlock(pos.above(2), false);
        level.removeBlock(pos.east().above(), false);
        level.setBlockAndUpdate(pos.south(), Blocks.STONE.defaultBlockState());
        h.assertTrue(WrenchActions.rotate(machine, player)
            && !machine.hasExtension("shaft") && !machine.hasExtension("cap"),
            "A broken group needs no clearance on rotation");
        h.assertTrue(!machine.hasExtension("sign"),
            "Rotation leaves the static part missing");
        level.removeBlock(pos.south(), false);
        reconcile(h, machine);
        h.assertTrue(WrenchActions.pickup(machine, player, wrench),
            "Pack machine");
        var bag = player.getInventory();
        var packed = bag.removeItemNoUpdate(bag.findSlotMatchingItem(bag.items
            .stream()
            .filter(
                s -> s.is(BuiltInRegistries.ITEM.get(MachineContent.PACKAGE)))
            .findFirst().orElseThrow()));
        player.setItemInHand(hand, packed);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos.below()), Direction.UP,
            pos.below(), false);
        h.assertTrue(
            packed.useOn(new UseOnContext(player, hand, hit)).consumesAction(),
            "Unpack machine");
        var restored = (DefinedMachineEntity) level.getBlockEntity(pos);
        reconcile(h, restored);
        h.assertTrue(
            !restored.hasExtension("shaft") && !restored.hasExtension("cap"),
            "Unpacking does not repair the group");
        h.assertTrue(!restored.hasExtension("sign"),
            "Unpacking leaves the static part missing");
        restored.energy.setStored(0);
        reconcile(h, restored);
        restored.energy.setStored(300);
        reconcile(h, restored);
        h.assertTrue(
            restored.hasExtension("shaft") && restored.hasExtension("cap"),
            "A new activation installs the entire mast");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void withdrawnCapCanReturnAfterShaftObstruction(
        GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var shaft = machine.getBlockPos().east();
        machine.energy.setStored(300);
        reconcile(h, machine);
        h.assertTrue(
            machine.hasExtension("shaft") && machine.hasExtension("cap"),
            "Initial group");
        level.setBlockAndUpdate(shaft, Blocks.STONE.defaultBlockState());
        reconcile(h, machine);
        h.assertTrue(level.isEmptyBlock(shaft.above()),
            "Withdraw the intact cap");
        var saved = machine.saveWithoutMetadata(level.registryAccess());
        machine.loadWithComponents(saved, level.registryAccess());
        level.removeBlock(shaft, false);
        reconcile(h, machine);
        h.assertTrue(
            machine.hasExtension("shaft") && machine.hasExtension("cap"),
            "A withdrawn cap remains eligible across a save");
        level.removeBlock(shaft.above(), false);
        reconcile(h, machine);
        reconcile(h, machine);
        h.assertTrue(
            !machine.hasExtension("shaft") && !machine.hasExtension("cap"),
            "A genuinely broken cap still disables the group");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unpackUsesTheSavedControllerShape(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        machine.features
            .findProcessor("still",
                zone.moddev.mc.lib.machine.feature.RecipeProcessor.class)
            .orElseThrow().pause();
        reconcile(h, machine);
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(pos.west(2)));
        var hand = InteractionHand.MAIN_HAND;
        var wrench = new ItemStack(MMDLib.MMD_WRENCH.get());
        player.setItemInHand(hand, wrench);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        h.assertTrue(WrenchActions.pickup(machine, player, wrench),
            "Pack paused controller");
        var bag = player.getInventory();
        var parcel = BuiltInRegistries.ITEM.get(MachineContent.PACKAGE);
        var packed = bag.removeItemNoUpdate(bag.findSlotMatchingItem(bag.items
            .stream().filter(s -> s.is(parcel)).findFirst().orElseThrow()));
        player.setItemInHand(hand, packed);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos.below()), Direction.UP,
            pos.below(), false);
        var chicken = net.minecraft.world.entity.EntityType.CHICKEN
            .create(level);
        chicken.setPos(Vec3.atBottomCenterOf(pos).add(0, 0, -.375));
        h.assertTrue(level.addFreshEntity(chicken),
            "Place chicken in north wall");
        try {
            h.assertTrue(
                !packed.useOn(new UseOnContext(player, hand, hit))
                    .consumesAction() && packed.getCount() == 1
                    && level.isEmptyBlock(pos),
                "The saved north wall must remain unobstructed");
            chicken.setPos(Vec3.atBottomCenterOf(pos).add(0, 0, .25));
            h.assertTrue(packed.useOn(new UseOnContext(player, hand, hit))
                .consumesAction()
                && level.getBlockEntity(pos) instanceof DefinedMachineEntity,
                "A chicken clear of the north wall permits unpacking");
        } finally {
            chicken.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rotationChecksTheControllerBeforeMovingItsMast(
        GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        machine.energy.setStored(300);
        machine.features
            .findProcessor("still",
                zone.moddev.mc.lib.machine.feature.RecipeProcessor.class)
            .orElseThrow().pause();
        reconcile(h, machine);
        var original = machine.getBlockState();
        var chicken = net.minecraft.world.entity.EntityType.CHICKEN
            .create(level);
        chicken.setPos(Vec3.atBottomCenterOf(pos).add(.25, 0, 0));
        h.assertTrue(level.addFreshEntity(chicken),
            "Place a chicken in the open east side of the controller");
        try {
            h.assertTrue(
                !WrenchActions.rotate(machine)
                    && machine.getBlockState() == original
                    && machine.hasExtension("shaft")
                    && level.isEmptyBlock(pos.south()),
                "The proposed east wall would overlap the chicken");
            chicken.setPos(Vec3.atBottomCenterOf(pos).add(-.25, 0, 0));
            h.assertTrue(
                WrenchActions.rotate(machine) && machine.hasExtension("shaft")
                    && level.isEmptyBlock(pos.east()),
                "A chicken clear of the east wall permits the entire rotation");
        } finally {
            chicken.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rotationChecksTheActiveCapShape(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        machine.energy.setStored(300);
        reconcile(h, machine);
        var target = pos.south().above();
        var chicken = net.minecraft.world.entity.EntityType.CHICKEN
            .create(level);
        chicken.setPos(Vec3.atBottomCenterOf(target));
        h.assertTrue(level.addFreshEntity(chicken),
            "Place a short entity under the proposed cap");
        try {
            h.assertTrue(
                !WrenchActions.rotate(machine) && machine.hasExtension("cap")
                    && level.isEmptyBlock(target),
                "The full-cube fallback would overlap the chicken");
            machine.features
                .findProcessor("still",
                    zone.moddev.mc.lib.machine.feature.RecipeProcessor.class)
                .orElseThrow().pause();
            h.assertTrue(
                WrenchActions.rotate(machine) && machine.hasExtension("cap")
                    && !level.isEmptyBlock(target),
                "The active top plate leaves room below it");
        } finally {
            chicken.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void mastWaitsForEveryCell(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var shaft = machine.getBlockPos().east();
        var cap = shaft.above();
        level.setBlockAndUpdate(cap, Blocks.STONE.defaultBlockState());
        machine.energy.setStored(300);
        reconcile(h, machine);
        h.assertTrue(
            machine.hasExtension("vent") && level.isEmptyBlock(shaft)
                && level.getBlockState(cap).is(Blocks.STONE)
                && !machine.extensionsReady(),
            "Obstructed cap suppresses the whole mast and preserves unrelated parts");
        level.removeBlock(cap, false);
        reconcile(h, machine);
        h.assertTrue(
            machine.hasExtension("shaft") && machine.hasExtension("cap")
                && machine.extensionsReady(),
            "The whole mast installs together");
        level.setBlockAndUpdate(shaft, Blocks.STONE.defaultBlockState());
        reconcile(h, machine);
        h.assertTrue(
            level.isEmptyBlock(cap)
                && level.getBlockState(shaft).is(Blocks.STONE),
            "A broken group retracts owned siblings only");
        machine.energy.setStored(0);
        reconcile(h, machine);
        h.assertTrue(
            machine.extensionsReady()
                && level.getBlockState(shaft).is(Blocks.STONE),
            "An inactive mast leaves the foreign block untouched");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void brokenSignTracksObstructionsWithoutRepair(
        GameTestHelper h) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(2, 2, 2));
        // Keep the always-active north panel in the same chunk so it cannot
        // independently schedule a cross-chunk status refresh.
        var pos = (origin.getZ() & 15) < 2 ? origin.south(2) : origin;
        var block = BuiltInRegistries.BLOCK.get(
            ResourceLocation.parse("mmdlib_companion:test/conditional_still"));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var machine = (DefinedMachineEntity) level.getBlockEntity(pos);
        var sign = pos.above(2);
        h.assertTrue(machine.hasExtension("sign"), "Sign starts installed");
        level.removeBlock(sign, false);
        h.runAfterDelay(5, () -> {
            h.assertTrue(
                level.isEmptyBlock(sign) && machine.features.condition(
                    "!$extensions.sign.present && !$extensions.sign.blocked"),
                "The controller has published the broken sign");
            level.setBlockAndUpdate(sign, Blocks.STONE.defaultBlockState());
        });
        h.runAfterDelay(30, () -> {
            h.assertTrue(
                machine.features.condition("$extensions.sign.blocked")
                    && level.getBlockState(sign).is(Blocks.STONE),
                "A later obstruction is reported without replacing it");
            level.removeBlock(sign, false);
        });
        h.runAfterDelay(55, () -> {
            h.assertTrue(
                level.isEmptyBlock(sign) && machine.features.condition(
                    "!$extensions.sign.blocked && !$extensions.sign.present"),
                "Removing the obstruction clears the warning without restoring the sign");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void blockedVentPausesAndRecovers(GameTestHelper h) {
        var machine = place(h);
        var level = h.getLevel();
        var above = machine.getBlockPos().above();
        h.assertTrue(
            machine.extensionsReady() && level.isEmptyBlock(above)
                && machine.extensionStatus("vent") == ExtensionStatus.INACTIVE,
            "Unrequested vent reserves no space");
        level.setBlockAndUpdate(above, Blocks.STONE.defaultBlockState());
        machine.fluids.fill(new FluidStack(Fluids.WATER, 250),
            FluidAction.EXECUTE);
        machine.energy.setStored(100);
        reconcile(h, machine);
        for (int i = 0; i < 5; i++)
            machine.serverTick();
        h.assertTrue(
            !machine.extensionsReady()
                && machine.extensionStatus("vent") == ExtensionStatus.BLOCKED
                && level.getBlockState(above).is(Blocks.STONE)
                && machine.fluids.getFluidInTank(0).getAmount() == 250,
            "Blocked vent preserves both the obstruction and recipe inputs");
        h.assertTrue(
            machine.features
                .condition("$extensions.vent.blocked && !$extensions.ready"),
            "Screen conditions see the blocked state");
        level.removeBlock(above, false);
        reconcile(h, machine);
        h.assertTrue(
            machine.features
                .condition("$extensions.vent.present && $extensions.ready"),
            "Screen conditions follow repairs");
        h.assertTrue(machine.hasExtension("vent") && machine.extensionsReady(),
            "Free space permits processing");
        for (int i = 0; i < 4; i++)
            machine.serverTick();
        h.assertTrue(machine.fluids.getFluidInTank(1).is(Fluids.LAVA),
            "Pending recipe completes");
        machine.energy.setStored(0);
        h.assertTrue(!level.isEmptyBlock(above),
            "Storage callbacks defer world changes");
        h.runAfterDelay(3, () -> {
            h.assertTrue(level.isEmptyBlock(above) && machine.extensionsReady(),
                "Retraction releases the cell");
            h.succeed();
        });
    }
}
