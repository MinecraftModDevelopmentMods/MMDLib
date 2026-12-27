package zone.moddev.mc.lib.api.automation;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/**
 * Installation policy for a top-row add-on. Only TRANSFER providers claim
 * transfer roles.
 */
@FunctionalInterface
public interface InventoryAddon {
    ResourceType<?> resource(ItemStack stack);

    default boolean accepts(ItemStack stack, ResourceGroup<?> group) {
        var transfer = stack.getCapability(AddonCapabilities.TRANSFER);
        return resource(stack) == group.type()
            && (transfer == null || transfer.accepts(group));
    }

    /** Multiple copies may work independently in the same resource group. */
    default boolean allowsParallel(ItemStack stack) {
        return false;
    }

    /** A passive add-on may constrain all access to its inventory. */
    default boolean acceptsResource(ItemStack stack, Object value,
        HolderLookup.Provider registries) {
        return true;
    }

    default boolean supportsFilters(ItemStack stack) {
        var transfer = stack.getCapability(AddonCapabilities.TRANSFER);
        return resource(stack).supportsFilters() && transfer != null
            && transfer.filters();
    }

    default boolean acceptsFilter(ItemStack addon, ItemStack filter) {
        var capability = filter.getCapability(AddonCapabilities.FILTER);
        return resource(addon).supportsFilters() && supportsFilters(addon)
            && capability != null
            && capability.supportsResource(filter, resource(addon));
    }
}
