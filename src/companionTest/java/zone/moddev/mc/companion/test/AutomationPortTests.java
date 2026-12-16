package zone.moddev.mc.companion.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.machine.neoforge.MachinePorts;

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
        var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK,
            pos.above(), Direction.UP);
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK,
            pos.above(), null);
        h.assertTrue(
            fluid.getTanks() == 1 && energy.receiveEnergy(50, false) == 50,
            "Tank subsets and explicit unsided energy work independently");
        level.removeBlock(pos.above(), false);
        h.assertTrue(
            !input.insertItem(0, stone, false).isEmpty()
                && energy.receiveEnergy(50, false) == 0,
            "Retained handlers are inert after removal");
        h.succeed();
    }
}
