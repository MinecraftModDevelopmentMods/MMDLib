package zone.moddev.mc.companion.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import zone.moddev.mc.lib.api.automation.AutomationInventory;
import zone.moddev.mc.lib.api.automation.AutomationTransfers;
import zone.moddev.mc.lib.api.automation.ConfigurableAddon;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.common.item.BasicTransferModules;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;
import zone.moddev.mc.lib.machine.neoforge.MachinePorts;
import zone.moddev.mc.lib.machine.neoforge.WrenchActions;

@GameTestHolder("mmdlib_companion")
@PrefixGameTestTemplate(false)
public final class AutomationPortTests {
    private static BlockPos place(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var block = BuiltInRegistries.BLOCK
            .get(ResourceLocation.parse("mmdlib_companion:test/access_points"));
        h.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        return pos;
    }

    @GameTest(template = "empty")
    public static void drawerPrefersClickedBlockOverMemory(GameTestHelper h) {
        var pos = place(h);
        var hopper = MachinePorts.at(h.getLevel(), pos.above());
        var inventory = hopper.inventory();
        int extension = inventory.index(hopper.groups().getFirst().id());
        int controller = inventory.index("cargo");
        h.assertTrue(
            inventory.groupAt(pos, extension) == controller
                && inventory.groupAt(pos.above(), controller) == extension
                && inventory.groupAt(pos, inventory.index("extra")) == inventory
                    .index("extra")
                && inventory.groupAt(pos.below(), extension) == extension,
            "Remember the group only when compatible with the clicked endpoint");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void repairedPortReplacesCachedHandler(GameTestHelper h) {
        var level = h.getLevel();
        var pos = place(h);
        var state = level.getBlockState(pos);
        state.tick(level, pos, level.random);
        var cache = BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK,
            level, pos.above(), Direction.UP);
        var first = cache.getCapability();
        h.assertTrue(first != null && first.getSlots() > 0, "Open hopper");
        level.removeBlock(pos.above(), false);
        h.assertTrue(cache.getCapability() == null, "Removal invalidates port");
        state.tick(level, pos, level.random);
        var repaired = cache.getCapability();
        h.assertTrue(
            repaired != null && repaired != first && repaired.getSlots() > 0
                && !first.insertItem(0, new ItemStack(Items.STONE), true)
                    .isEmpty(),
            "Repair replaces the cached miss without reviving old access");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reopenedExtensionNotifiesShapeNeighbours(
        GameTestHelper h) {
        var level = h.getLevel();
        var pos = place(h);
        var state = level.getBlockState(pos);
        var sides = MachinePorts.at(level, pos.above()).groups().get(1).sides();
        sides.disabledFaces(java.util.Set.of(RelativeFace.TOP));
        state.tick(level, pos, level.random);
        var probe = pos.above(2);
        level.setBlockAndUpdate(probe,
            Blocks.OBSERVER.defaultBlockState().setValue(
                net.minecraft.world.level.block.ObserverBlock.FACING,
                Direction.DOWN));
        h.assertTrue(
            !level.getBlockTicks().hasScheduledTick(probe, Blocks.OBSERVER),
            "Observer starts idle");
        sides.disabledFaces(java.util.Set.of());
        state.tick(level, pos, level.random);
        h.assertTrue(
            level.getBlockTicks().hasScheduledTick(probe, Blocks.OBSERVER),
            "Reopening the port updates shapes at the extension");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void paidBatchDoesNotCloseItsOwnPort(GameTestHelper h) {
        var level = h.getLevel();
        var pos = place(h);
        var host = (DefinedMachineEntity) level.getBlockEntity(pos);
        host.energy.setStored(32);
        var inventory = host.resources.automation();
        int index = inventory.index("extra");
        var source = pos
            .relative(inventory.group(index).world(RelativeFace.RIGHT));
        level.setBlockAndUpdate(source, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(source);
        chest.setItem(0, new ItemStack(Items.STONE));
        inventory.slots().setStackInSlot(
            AutomationInventory.addonSlot(index, 0),
            new ItemStack(Items.BLAZE_ROD));
        h.runAfterDelay(22, () -> {
            h.assertTrue(
                chest.getItem(0).isEmpty() && host.items.inventory("extra")
                    .getStackInSlot(0).is(Items.STONE)
                    && host.energy.stored() == 28,
                "Only the delivered item costs FE");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void reopenedPortInvalidatesCachedMiss(GameTestHelper h) {
        var level = h.getLevel();
        var pos = place(h);
        var host = (DefinedMachineEntity) level.getBlockEntity(pos);
        var state = level.getBlockState(pos);
        host.energy.setStored(50);
        state.tick(level, pos, level.random);
        host.energy.setStored(0);
        var cache = BlockCapabilityCache.create(Capabilities.FluidHandler.BLOCK,
            level, pos.above(), Direction.UP);
        h.assertTrue(cache.getCapability() == null, "Water port closed");
        host.energy.setStored(50);
        state.tick(level, pos, level.random);
        h.assertTrue(cache.getCapability() != null,
            "Same-tick reopening clears the cached miss");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unavailableViewPreservesTransferState(GameTestHelper h) {
        var host = PortingHooksTests.place(h, "test/paid_output");
        h.getLevel().setBlockAndUpdate(host.getBlockPos().below(),
            Blocks.WAXED_COPPER_BLOCK.defaultBlockState());
        var inventory = host.resources.automation();
        inventory.slots().setStackInSlot(
            AutomationInventory.addonSlot(inventory.index("energy"), 0),
            new ItemStack(Items.QUARTZ));
        host.energy.setStored(64);
        var endpoint = (TestAutomationCapabilities.UnavailableEndpoint) inventory
            .neighbour(Capabilities.EnergyStorage.BLOCK, Direction.DOWN);
        AutomationTransfers.tick(inventory, host.energy);
        h.assertTrue(
            endpoint.attempts == 1
                && inventory.existingTransferState("energy", 0) == null,
            "A refused view must not create transfer state");
        var state = inventory.transferState("energy", 0);
        state.putInt("face", RelativeFace.FRONT.ordinal());
        var before = state.copy();
        AutomationTransfers.tick(inventory, host.energy);
        h.assertTrue(
            endpoint.attempts == 2 && before.equals(state)
                && host.energy.stored() == 64,
            "A refused view must preserve the previous face, metadata and power");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void energyExportsBudgetPayloadAndFee(GameTestHelper h) {
        var host = PortingHooksTests.place(h, "test/paid_output");
        var level = h.getLevel();
        var target = host.getBlockPos().below();
        level.setBlockAndUpdate(target,
            BuiltInRegistries.BLOCK
                .get(
                    ResourceLocation.parse("mmdlib_companion:battery_workshop"))
                .defaultBlockState());
        var sink = (DefinedMachineEntity) level.getBlockEntity(target);
        var inventory = host.resources.automation();
        inventory.slots().setStackInSlot(
            AutomationInventory.addonSlot(inventory.index("energy"), 0),
            new ItemStack(Items.QUARTZ));
        host.energy.setStored(64);
        AutomationTransfers.tick(inventory, host.energy);
        h.assertTrue(sink.energy.stored() == 32 && host.energy.stored() == 0,
            "32 FE delivered and 32 FE spent on the transfer");
        var payer = new zone.moddev.mc.lib.api.capabilities.EnergyBuffer(64,
            64);
        payer.setStored(64);
        host.energy.setStored(64);
        AutomationTransfers.tick(inventory, payer);
        h.assertTrue(
            sink.energy.stored() == 96 && host.energy.stored() == 0
                && payer.stored() == 0,
            "A separate payer permits the full batch");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dockAndBatteryRespectLiveExportPolicy(GameTestHelper h) {
        var host = PortingHooksTests.place(h, "test/implicit_ports");
        var level = h.getLevel();
        var pos = host.getBlockPos();
        var cap = Capabilities.EnergyStorage.BLOCK;
        host.energy.setStored(200);
        var base = level.getCapability(cap, pos, null);
        var output = level.getCapability(cap, pos.above(), Direction.DOWN);
        var right = RelativeFace.RIGHT.toWorld(host.facing());
        var denied = level.getCapability(cap, pos.above(), right);
        h.assertTrue(denied != null,
            "The dock exposes an energy port on its right face");
        h.assertTrue(
            base.extractEnergy(50, false) == 50
                && output.extractEnergy(50, false) == 50 && !output.canReceive()
                && denied.extractEnergy(50, false) == 0,
            "Implicit controller export survives and the dock enforces provider limits");
        host.features
            .findProcessor("battery",
                zone.moddev.mc.companion.BatteryBank.class)
            .orElseThrow().setPaused(true);
        h.assertTrue(
            output.extractEnergy(50, false) == 0
                && base.extractEnergy(50, false) == 0,
            "Retained views obey the provider when it pauses");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dockDoesNotRenumberControllerSlots(GameTestHelper h) {
        var host = PortingHooksTests.place(h, "test/implicit_ports");
        var level = h.getLevel();
        var pos = host.getBlockPos();
        var cap = Capabilities.ItemHandler.BLOCK;
        var inventory = host.resources.automation();
        int left = inventory.index("left_output");
        host.items.inventory("left_output").setStackInSlot(0,
            new ItemStack(Items.DIAMOND));
        host.items.inventory("right_output").setStackInSlot(0,
            new ItemStack(Items.COAL));
        var before = level.getCapability(cap, pos, Direction.NORTH);
        inventory.group(left).sides().set(RelativeFace.FRONT, IoMode.DISABLED);
        var after = level.getCapability(cap, pos, Direction.NORTH);
        h.assertTrue(
            after.getSlots() == host.items.getSlots()
                && before.getSlots() == after.getSlots()
                && after.extractItem(1, 1, true).isEmpty()
                && after.extractItem(3, 1, true).is(Items.COAL),
            "Disabling a face never shifts a later output");
        var filter = new ItemStack(BuiltInRegistries.ITEM
            .get(ResourceLocation.parse("mmdlib:basic_item_filter")));
        inventory.slots().setStackInSlot(AutomationInventory.addonSlot(left, 0),
            filter);
        h.assertTrue(
            level.getCapability(cap, pos, null).extractItem(1, 1, true)
                .isEmpty()
                && level.getCapability(cap, pos.above(), Direction.UP)
                    .extractItem(0, 1, true).is(Items.DIAMOND),
            "Only the controller sees its empty whitelist");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void failedEditsLeaveBothStacksAlone(GameTestHelper h) {
        var original = new ItemStack(net.minecraft.world.item.Items.PAPER);
        var cursor = new ItemStack(net.minecraft.world.item.Items.COAL, 4);
        var provider = new ConfigurableAddon() {
            @Override
            public ResourceLocation editorType(ItemStack stack) {
                return ResourceLocation.parse("example:edit");
            }
            @Override
            public boolean edit(ItemStack stack, String id, int index,
                String value, ItemStack sample,
                net.minecraft.core.HolderLookup.Provider registries) {
                sample.shrink(1);
                configure(stack, new net.minecraft.nbt.CompoundTag());
                if (index == 1)
                    stack.grow(1);
                return index != 0;
            }
        };
        var before = original.copy();
        for (int i = 0; i < 3; i++) {
            var result = ConfigurableAddon.editedCopy(provider, original,
                "control", i, "", cursor, h.getLevel().registryAccess());
            h.assertTrue(
                result.isEmpty() == (i != 2)
                    && ItemStack.matches(before, original)
                    && cursor.getCount() == 4,
                "Reject failed or resized edits and isolate both inputs");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dynamicFaceChangesPreservePortIdentity(
        GameTestHelper h) {
        var pos = place(h);
        var groups = MachinePorts.at(h.getLevel(), pos.above()).groups();
        var group = groups.getFirst();
        var key = group.definitionKey();
        var sides = group.sides();
        sides.disabledFaces(java.util.Set.of(RelativeFace.TOP));
        h.assertTrue(
            !sides.faceAvailable(RelativeFace.TOP)
                && key.equals(group.definitionKey()),
            "Temporary mask can synchronize without changing menu identity");
        sides.disabledFaces(java.util.Set.of());
        h.assertTrue(
            sides.faceAvailable(RelativeFace.TOP)
                && sides.get(RelativeFace.TOP) == IoMode.DISABLED
                && !sides.faceAvailable(RelativeFace.FRONT)
                && key.equals(group.definitionKey()),
            "XML exclusions stay in force after re-enabling");
        var fixed = groups.get(1).sides();
        h.assertTrue(
            !fixed.configurable()
                && fixed.get(RelativeFace.TOP) == IoMode.INPUT,
            "Fixed port starts in its declared mode");
        fixed.disabledFaces(java.util.Set.of(RelativeFace.TOP));
        h.assertTrue(fixed.get(RelativeFace.TOP) == IoMode.DISABLED,
            "Temporary mask closes the fixed port");
        fixed.disabledFaces(java.util.Set.of());
        fixed.set(RelativeFace.TOP, IoMode.DISABLED);
        h.assertTrue(
            fixed.get(RelativeFace.TOP) == IoMode.INPUT
                && !fixed.faceAvailable(RelativeFace.FRONT),
            "Unmasking restores only the declared fixed mode");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void portSettingsSurvivePackagingAndPullFromExtension(
        GameTestHelper h) {
        var pos = place(h);
        var level = h.getLevel();
        var access = MachinePorts.at(level, pos.above());
        var host = access.owner();
        var group = access.groups().getFirst();
        var inventory = access.inventory();
        var slot = AutomationInventory.addonSlot(inventory.index(group.id()),
            0);
        var puller = new ItemStack(BuiltInRegistries.ITEM
            .get(BasicTransferModules.ITEM_PULLER.type()));
        h.assertTrue(
            inventory.slots().insertItem(slot, puller, false).isEmpty(),
            "Install on hopper");
        group.sides().set(RelativeFace.LEFT, IoMode.DISABLED);
        var settings = WrenchActions.copy(host);
        var saved = host.saveWithoutMetadata(level.registryAccess());
        var preview = (DefinedMachineEntity) host.getType().create(pos,
            host.getBlockState());
        preview.loadWithComponents(saved, level.registryAccess());
        var restored = preview.resources.automation();
        h.assertTrue(
            restored.slots().getStackInSlot(slot).is(puller.getItem())
                && restored.group(restored.index(group.id())).sides()
                    .get(RelativeFace.LEFT) == IoMode.DISABLED,
            "Package restores the extension's module and settings");
        preview.setRemoved();
        inventory.slots().extractItem(slot, 1, false);
        group.sides().set(RelativeFace.LEFT, IoMode.INPUT);
        h.assertTrue(
            WrenchActions.paste(host, settings)
                && group.sides().get(RelativeFace.LEFT) == IoMode.DISABLED
                && inventory.slots().getStackInSlot(slot).isEmpty(),
            "Wrench restores only settings");
        inventory.slots().insertItem(slot, puller.copy(), false);
        var source = pos.above(2);
        level.setBlockAndUpdate(source, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(source);
        chest.setItem(0, new ItemStack(Items.DIAMOND));
        h.runAfterDelay(22, () -> {
            h.assertTrue(
                chest.getItem(0).isEmpty() && host.items.inventory("cargo")
                    .getStackInSlot(0).is(Items.DIAMOND),
                "Puller targets the chest above the extension");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void portFilterDoesNotLeakAcrossTheSharedStore(
        GameTestHelper h) {
        var pos = place(h);
        var level = h.getLevel();
        var access = MachinePorts.at(level, pos.above());
        var inventory = access.inventory();
        int g = inventory.index(access.groups().getFirst().id());
        var filter = new ItemStack(BuiltInRegistries.ITEM
            .get(ResourceLocation.parse("mmdlib:basic_item_filter")));
        int locked = inventory.index(access.groups().get(1).id());
        h.assertTrue(!inventory
            .accepts(AutomationInventory.addonSlot(locked, 0), filter),
            "Addons disabled on extra");
        h.assertTrue(
            inventory.slots()
                .insertItem(AutomationInventory.addonSlot(g, 0), filter, false)
                .isEmpty()
                && inventory.editAddon(g, 0, inventory.generation(g, 0),
                    inventory.revision(g, 0), "samples", 0, "sample",
                    new ItemStack(Items.DIAMOND), level.registryAccess()),
            "Configure an extension whitelist");
        var top = level.getCapability(Capabilities.ItemHandler.BLOCK,
            pos.above(), Direction.UP);
        var front = level.getCapability(Capabilities.ItemHandler.BLOCK, pos,
            Direction.NORTH);
        h.assertTrue(
            !top.insertItem(0, new ItemStack(Items.STONE), false).isEmpty()
                && top.insertItem(0, new ItemStack(Items.DIAMOND), false)
                    .isEmpty(),
            "Port filter applies to passive insertion");
        access.owner().items.inventory("cargo").setStackInSlot(1,
            new ItemStack(Items.STONE));
        h.assertTrue(front.extractItem(1, 1, false).is(Items.STONE),
            "Controller output has its own filters");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void accessPointsShareContentsAndIsolatePermissions(
        GameTestHelper h) {
        var pos = place(h);
        var level = h.getLevel();
        var cap = Capabilities.ItemHandler.BLOCK;
        var input = level.getCapability(cap, pos.above(), Direction.UP);
        var output = level.getCapability(cap, pos, Direction.NORTH);
        h.assertTrue(
            input.getSlots() == 3 && output.getSlots() == 2
                && level.getCapability(cap, pos.above(), null) == null
                && level.getCapability(cap, pos, Direction.UP) == null,
            "Only exposed groups are visible on the chosen physical face");
        var stone = new ItemStack(Items.STONE);
        h.assertTrue(
            input.insertItem(0, stone, true).isEmpty()
                && output.getStackInSlot(0).isEmpty(),
            "Simulated insertion leaves the controller untouched");
        h.assertTrue(
            input.insertItem(0, stone, false).isEmpty()
                && input.extractItem(0, 1, false).isEmpty()
                && output.extractItem(0, 1, false).is(Items.STONE),
            "One store, separate permissions");
        var port = MachinePorts.at(level, pos.above());
        var fixed = port.groups().get(1);
        h.assertTrue(!fixed.cycle(RelativeFace.TOP, IoMode.INPUT, false),
            "Fixed access cannot be edited");
        var fluids = Capabilities.FluidHandler.BLOCK;
        h.assertTrue(
            level.getCapability(fluids, pos.above(), Direction.UP) == null,
            "Water port starts closed");
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK,
            pos.above(), null);
        h.assertTrue(energy.receiveEnergy(50, false) == 50,
            "Explicit unsided energy port");
        var fluid = level.getCapability(fluids, pos.above(), Direction.UP);
        h.assertTrue(fluid.getTanks() == 1,
            "Activation exposes only the water tank");
        port.owner().energy.setStored(0);
        h.assertTrue(fluid.getTanks() == 0,
            "Disabled port revokes retained tank access");
        level.removeBlock(pos.above(), false);
        h.assertTrue(
            !input.insertItem(0, stone, false).isEmpty()
                && energy.receiveEnergy(50, false) == 0,
            "Retained handlers are inert after removal");
        h.succeed();
    }
}
