package zone.moddev.mc.lib.machine.neoforge;

import java.util.List;

import net.minecraft.world.item.ItemStack;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

import zone.moddev.mc.lib.machine.ingredient.FluidAmount;
import zone.moddev.mc.lib.machine.inventory.ItemGroup;
import zone.moddev.mc.lib.machine.inventory.MachineInventory;
import zone.moddev.mc.lib.machine.inventory.MachineTx;

public final class FluidContainers {
    private FluidContainers() {
    }

    /**
     * Keep one matching tool when using tank fallback. A null tank disables
     * fallback.
     */
    public static boolean store(MachineInventory resources, String input,
        int slot, String output, String tank, FluidAmount dose,
        java.util.function.Predicate<ItemStack> reusable) {
        try (var tx = resources.begin()) {
            if (!stage(resources, tx, resources.items(input), slot, output,
                tank, dose, reusable))
                return false;
            tx.commit();
            return true;
        }
    }
    /** The caller must roll back the enclosing transaction on failure. */
    public static boolean stage(MachineInventory resources,
        MachineTx transaction, ItemGroup tools, int slotIndex,
        String outputName, String tank, FluidAmount dose,
        java.util.function.Predicate<ItemStack> reusable) {
        var tool = tools.peek(slotIndex);
        var handler = containerHandler(tool);
        var fluid = new FluidStack(dose.fluid(), dose.amount(),
            dose.components());
        boolean reserveTool = tank != null && reusable.test(tool.copy());
        if (tools.free(slotIndex) == 0 || handler == null
            || (!reserveTool && handler.fill(fluid, FluidAction.SIMULATE) <= 0))
            return false;

        var output = resources.items(outputName);
        if (output == tools)
            throw new IllegalArgumentException(
                "Separate input and output required");
        int remaining = dose.amount();
        for (int slot = 0; slot < output.size() && remaining > 0; slot++) {
            while (remaining > 0 && output.free(slot) > 0) {
                var partial = containerHandler(output.peek(slot));
                if (partial == null || !holds(partial, fluid))
                    break;
                int filled = fill(partial, fluid, remaining);
                if (filled == 0)
                    break;
                var result = partial.getContainer();
                var taken = new long[output.size()];
                taken[slot] = 1;
                if (!output.fits(List.of(result), taken))
                    break;
                if (output.extract(slot, 1, transaction) != 1
                    || output.insert(result, transaction) != result.getCount())
                    return false;
                remaining -= filled;
            }
        }

        while (remaining > 0 && handler != null
            && tools.free(slotIndex) > (reserveTool ? 1 : 0)) {
            int filled = fill(handler, fluid, remaining);
            var result = handler.getContainer();
            if (filled == 0 || !output.fits(List.of(result)))
                break;
            if (tools.extract(slotIndex, 1, transaction) != 1
                || output.insert(result, transaction) != result.getCount())
                return false;
            remaining -= filled;
            if (remaining > 0)
                handler = containerHandler(tools.peek(slotIndex));
        }
        if (remaining == 0)
            return true;
        // Keep one empty vanilla bucket to route fluid that could not go into
        // items.
        return reserveTool && resources.fluids(tank)
            .insert(dose.withAmount(remaining), transaction) == remaining;
    }

    public static IFluidHandlerItem containerHandler(ItemStack stack) {
        return stack.isEmpty()
            ? null
            : FluidUtil.getFluidHandler(stack.copyWithCount(1)).orElse(null);
    }

    private static boolean holds(IFluidHandlerItem handler, FluidStack fluid) {
        for (int tank = 0; tank < handler.getTanks(); tank++) {
            if (FluidStack
                .isSameFluidSameComponents(handler.getFluidInTank(tank), fluid))
                return true;
        }
        return false;
    }

    private static int fill(IFluidHandlerItem handler, FluidStack fluid,
        int amount) {
        int filled = handler.fill(fluid.copyWithAmount(amount),
            FluidAction.EXECUTE);
        return filled > 0 && filled <= amount
            && !handler.getContainer().isEmpty() ? filled : 0;
    }
}
