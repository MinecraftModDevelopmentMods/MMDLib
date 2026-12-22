package zone.moddev.mc.lib.api.capabilities;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mmdlib")
@PrefixGameTestTemplate(false)
public final class ItemDistributionTests {
    @GameTest(template = "empty")
    public static void cumulativeAndStalePlans(GameTestHelper h) {
        var storage = new ItemStorage(1).limit(2, 0);
        var target = ItemDistribution.Destination.output(storage);
        var one = new ItemStack(Items.WHEAT);
        h.assertTrue(
            ItemDistribution.plan(List.of(one, one, one), target, target)
                .isEmpty() && storage.getStackInSlot(0).isEmpty(),
            "Repeated routes share capacity");
        var plan = ItemDistribution.plan(List.of(one, one), target)
            .orElseThrow();
        storage.setStackInSlot(0, new ItemStack(Items.DIRT));
        h.assertTrue(!plan.commit() && storage.getStackInSlot(0).is(Items.DIRT),
            "Stale plan preserves intervening edits");
        h.succeed();
    }
}
