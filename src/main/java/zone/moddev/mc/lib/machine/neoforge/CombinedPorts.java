package zone.moddev.mc.lib.machine.neoforge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.item.ItemStack;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Capture addresses once. Invalidating an earlier child never redirects a later
 * slot.
 */
final class CombinedPorts {
    private CombinedPorts() {
    }
    private record Address<T>(T handler, int index) {
    }
    private static <T> List<Address<T>> addresses(List<T> handlers,
        java.util.function.ToIntFunction<T> size) {
        var addresses = new ArrayList<Address<T>>();
        for (var h : handlers) {
            int count = size.applyAsInt(h);
            for (int i = 0; i < count; i++)
                addresses.add(new Address<>(h, i));
        }
        return List.copyOf(addresses);
    }

    static IItemHandler items(List<IItemHandler> handlers) {
        var slots = addresses(handlers, IItemHandler::getSlots);
        return new IItemHandler() {
            private boolean valid(int i) {
                return i >= 0 && i < slots.size();
            }
            public int getSlots() {
                return slots.size();
            }
            public ItemStack getStackInSlot(int i) {
                if (!valid(i))
                    return ItemStack.EMPTY;
                var slot = slots.get(i);
                return slot.handler.getStackInSlot(slot.index);
            }
            public ItemStack insertItem(int i, ItemStack stack,
                boolean simulate) {
                if (!valid(i))
                    return stack;
                var slot = slots.get(i);
                return slot.handler.insertItem(slot.index, stack, simulate);
            }
            public ItemStack extractItem(int i, int amount, boolean simulate) {
                if (!valid(i))
                    return ItemStack.EMPTY;
                var slot = slots.get(i);
                return slot.handler.extractItem(slot.index, amount, simulate);
            }
            public boolean isItemValid(int i, ItemStack stack) {
                if (!valid(i))
                    return false;
                var slot = slots.get(i);
                return slot.handler.isItemValid(slot.index, stack);
            }
            public int getSlotLimit(int i) {
                if (!valid(i))
                    return 0;
                var slot = slots.get(i);
                return slot.handler.getSlotLimit(slot.index);
            }
        };
    }

    static IFluidHandler fluids(List<IFluidHandler> handlers) {
        var tanks = addresses(handlers, IFluidHandler::getTanks);
        return new IFluidHandler() {
            private boolean valid(int i) {
                return i >= 0 && i < tanks.size();
            }
            public int getTanks() {
                return tanks.size();
            }
            public FluidStack getFluidInTank(int i) {
                if (!valid(i))
                    return FluidStack.EMPTY;
                var tank = tanks.get(i);
                return tank.handler.getFluidInTank(tank.index);
            }
            public int getTankCapacity(int i) {
                if (!valid(i))
                    return 0;
                var tank = tanks.get(i);
                return tank.handler.getTankCapacity(tank.index);
            }
            public boolean isFluidValid(int i, FluidStack stack) {
                if (!valid(i))
                    return false;
                var tank = tanks.get(i);
                return tank.handler.isFluidValid(tank.index, stack);
            }
            public int fill(FluidStack stack, FluidAction action) {
                int filled = 0;
                for (var handler : handlers) {
                    if (filled >= stack.getAmount())
                        break;
                    filled += handler.fill(
                        stack.copyWithAmount(stack.getAmount() - filled),
                        action);
                }
                return filled;
            }
            public FluidStack drain(FluidStack stack, FluidAction action) {
                for (var handler : handlers) {
                    var drained = handler.drain(stack, action);
                    if (!drained.isEmpty())
                        return drained;
                }
                return FluidStack.EMPTY;
            }
            public FluidStack drain(int amount, FluidAction action) {
                for (var handler : handlers) {
                    var drained = handler.drain(amount, action);
                    if (!drained.isEmpty())
                        return drained;
                }
                return FluidStack.EMPTY;
            }
        };
    }
}
