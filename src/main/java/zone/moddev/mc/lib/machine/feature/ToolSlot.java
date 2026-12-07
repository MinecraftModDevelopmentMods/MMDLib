package zone.moddev.mc.lib.machine.feature;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.machine.inventory.MachineInventory;

/**
 * Single-tool socket. Wear callbacks receive a detached copy and must have no
 * external effects.
 */
public record ToolSlot(String group, int slot, BooleanSupplier enabled,
    Predicate<ItemStack> accepts) {
    public boolean allows(ItemStack candidate) {
        return enabled.getAsBoolean() && !candidate.isEmpty()
            && accepts.test(candidate);
    }
    public boolean use(MachineInventory inventory,
        UnaryOperator<ItemStack> wear, boolean simulate) {
        try (var tx = inventory.begin()) {
            if (!stage(inventory.items(group), wear, tx))
                return false;
            if (!simulate)
                tx.commit();
            return true;
        }
    }
    /**
     * Join a larger operation. The enclosing transaction must roll back on
     * failure.
     */
    public boolean stage(zone.moddev.mc.lib.machine.inventory.ItemGroup tools,
        UnaryOperator<ItemStack> wear,
        zone.moddev.mc.lib.machine.inventory.MachineTx tx) {
        var stack = tools.peek(slot);
        if (!allows(stack) || tools.free(slot) != 1 || stack.getCount() != 1)
            return false;
        var result = wear.apply(stack.copy());
        if (!result.isEmpty() && (result.getCount() != 1 || !allows(result)))
            return false;
        return tools.extract(slot, 1, tx) == 1
            && (result.isEmpty() || tools.insert(slot, result, tx) == 1);
    }
    /**
     * Fixed wear for machine tools. Use a custom callback for enchantment-aware
     * rules.
     */
    public static UnaryOperator<ItemStack> damage(int points,
        ItemStack replacement) {
        if (points < 0)
            throw new IllegalArgumentException();
        return stack -> {
            if (!stack.isDamageableItem())
                return stack;
            if (points >= stack.getMaxDamage() - stack.getDamageValue())
                return replacement.copy();
            stack.setDamageValue(stack.getDamageValue() + points);
            return stack;
        };
    }
}
