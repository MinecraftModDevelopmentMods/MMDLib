package zone.moddev.mc.companion.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity.ExtensionStatus;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;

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
