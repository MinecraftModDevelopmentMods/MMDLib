package zone.moddev.mc.lib.machine.recipe;
import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import zone.moddev.mc.lib.api.capabilities.EnergyBuffer;
import zone.moddev.mc.lib.api.capabilities.ItemStorage;
import zone.moddev.mc.lib.machine.ingredient.MachineIngredient;
import zone.moddev.mc.lib.machine.inventory.MachineInventory;
import zone.moddev.mc.lib.machine.neoforge.StorageGroups;
@GameTestHolder("mmdlib")
@PrefixGameTestTemplate(false)
public final class GeneratorCycleTests {
    @GameTest(template = "empty")
    public static void partialBurnSurvivesFullBuffer(GameTestHelper h) {
        var items = new ItemStorage(3);
        items.setStackInSlot(0, new ItemStack(Items.COAL));
        items.setStackInSlot(1, new ItemStack(Items.DIAMOND));
        var buffer = new EnergyBuffer(3, 3, 3);
        var inventory = MachineInventory.builder()
            .group("fuel", StorageGroups.items(items, 0, 1))
            .group("out", StorageGroups.items(items, 2))
            .group("power", StorageGroups.energy(buffer)).build();
        var recipe = new MachineRecipe(
            Map.of("fuel", List.of(
                new MachineIngredient.ItemPart(Ingredient.of(Items.COAL), 1),
                new MachineIngredient.ItemPart(Ingredient.of(Items.DIAMOND), 1,
                    false))),
            Map.of("out", List.of(new MachineProduct.ItemProduct(
                new ItemStack(Items.CLAY_BALL), 1))),
            1);
        var cycle = new GeneratorCycle(inventory, "power");
        var random = h.getLevel().random;
        h.assertTrue(cycle.ignite(List.of(new GeneratorCycle.Fuel(
            ResourceLocation.parse("test:coal"), recipe, 5, 4))), "ignite");
        h.assertTrue(cycle.tick(random) == 3 && cycle.tick(random) == 0,
            "bounded generation");
        var saved = cycle.active().orElseThrow();
        h.assertTrue(saved.remaining() == 2, "full buffer must preserve fuel");
        saved.plan().release(inventory);
        var resumed = new GeneratorCycle(inventory, "power");
        h.assertTrue(resumed.restore(saved), "restore reserved burn");
        buffer.extract(3, false);
        h.assertTrue(resumed.tick(random) == 2 && resumed.active().isEmpty(),
            "finish once");
        h.assertTrue(
            items.getStackInSlot(0).isEmpty()
                && items.getStackInSlot(1).is(Items.DIAMOND)
                && items.getStackInSlot(2).is(Items.CLAY_BALL),
            "consume fuel and retain catalyst");
        h.succeed();
    }
}
