package zone.moddev.mc.lib.machine.neoforge;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.world.item.ItemStack;

import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Live port adapters. An expired binding returns null. A null index list
 * preserves native numbering.
 */
final class PortViews {
    private PortViews() {
    }
    private static int index(List<Integer> members, int i) {
        return members == null
            ? i
            : i < 0 || i >= members.size() ? -1 : members.get(i);
    }
    static IItemHandler items(Supplier<IItemHandler> source, boolean input,
        boolean output, List<Integer> members, Predicate<Object> accepts) {
        return new IItemHandler() {
            private boolean slot(IItemHandler handler, int slot) {
                return handler != null && slot >= 0
                    && slot < handler.getSlots();
            }
            @Override
            public int getSlots() {
                var h = source.get();
                return h == null
                    ? 0
                    : members == null ? h.getSlots() : members.size();
            }
            @Override
            public ItemStack getStackInSlot(int slot) {
                slot = index(members, slot);
                var h = source.get();
                return slot(h, slot)
                    ? h.getStackInSlot(slot).copy()
                    : ItemStack.EMPTY;
            }
            @Override
            public ItemStack insertItem(int slot, ItemStack stack,
                boolean simulate) {
                slot = index(members, slot);
                var h = source.get();
                return input && slot(h, slot) && accepts.test(stack)
                    ? h.insertItem(slot, stack, simulate)
                    : stack;
            }
            @Override
            public ItemStack extractItem(int slot, int amount,
                boolean simulate) {
                slot = index(members, slot);
                var h = source.get();
                return output && slot(h, slot) && amount > 0
                    && accepts.test(h.getStackInSlot(slot))
                        ? h.extractItem(slot, amount, simulate)
                        : ItemStack.EMPTY;
            }
            @Override
            public int getSlotLimit(int slot) {
                slot = index(members, slot);
                var h = source.get();
                return slot(h, slot) ? h.getSlotLimit(slot) : 0;
            }
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                slot = index(members, slot);
                var h = source.get();
                return input && slot(h, slot) && accepts.test(stack)
                    && h.isItemValid(slot, stack);
            }
        };
    }
    static IFluidHandler fluids(Supplier<IFluidHandler> source, boolean input,
        boolean output, List<Integer> members) {
        return new IFluidHandler() {
            private boolean tank(IFluidHandler h, int tank) {
                return h != null && tank >= 0 && tank < h.getTanks();
            }
            @Override
            public int getTanks() {
                var h = source.get();
                return h == null
                    ? 0
                    : members == null ? h.getTanks() : members.size();
            }
            @Override
            public FluidStack getFluidInTank(int tank) {
                tank = index(members, tank);
                var h = source.get();
                return tank(h, tank)
                    ? h.getFluidInTank(tank).copy()
                    : FluidStack.EMPTY;
            }
            @Override
            public int getTankCapacity(int tank) {
                tank = index(members, tank);
                var h = source.get();
                return tank(h, tank) ? h.getTankCapacity(tank) : 0;
            }
            @Override
            public boolean isFluidValid(int tank, FluidStack stack) {
                tank = index(members, tank);
                var h = source.get();
                return input && tank(h, tank) && h.isFluidValid(tank, stack);
            }
            @Override
            public int fill(FluidStack stack, FluidAction action) {
                var h = source.get();
                return h != null && input ? h.fill(stack, action) : 0;
            }
            @Override
            public FluidStack drain(FluidStack stack, FluidAction action) {
                var h = source.get();
                return h != null && output
                    ? h.drain(stack, action)
                    : FluidStack.EMPTY;
            }
            @Override
            public FluidStack drain(int amount, FluidAction action) {
                var h = source.get();
                return h != null && output && amount > 0
                    ? h.drain(amount, action)
                    : FluidStack.EMPTY;
            }
        };
    }
    static IEnergyStorage energy(Supplier<IEnergyStorage> source, boolean input,
        boolean output) {
        return new IEnergyStorage() {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                var h = source.get();
                return h != null && input && amount > 0
                    ? h.receiveEnergy(amount, simulate)
                    : 0;
            }
            @Override
            public int extractEnergy(int amount, boolean simulate) {
                var h = source.get();
                return h != null && output && amount > 0
                    ? h.extractEnergy(amount, simulate)
                    : 0;
            }
            @Override
            public int getEnergyStored() {
                var h = source.get();
                return h == null ? 0 : h.getEnergyStored();
            }
            @Override
            public int getMaxEnergyStored() {
                var h = source.get();
                return h == null ? 0 : h.getMaxEnergyStored();
            }
            @Override
            public boolean canExtract() {
                var h = source.get();
                return h != null && output && h.canExtract();
            }
            @Override
            public boolean canReceive() {
                var h = source.get();
                return h != null && input && h.canReceive();
            }
        };
    }
}
