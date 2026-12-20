package zone.moddev.mc.lib.api.automation;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/**
 * A filter's predicate and editor are item-provided, and have no dependency on
 * a client screen.
 */
public interface InventoryFilter extends InventoryAddon, ConfigurableAddon {
    /** Generic attachments may support several payload types. */
    default boolean supportsResource(ItemStack filter, ResourceType<?> type) {
        return resource(filter) == type;
    }

    @Override
    default boolean acceptsResource(ItemStack stack, Object value,
        HolderLookup.Provider registries) {
        return registries != null && matches(stack, value, registries);
    }

    @Override
    default String storageKey() {
        return "mmdlib_filter";
    }

    @Override
    default Button button(ItemStack stack) {
        return new Button(0, net.minecraft.network.chat.Component
            .translatable("screen.mmdlib.automation.filter"));
    }

    boolean matches(ItemStack filter, Object resource,
        HolderLookup.Provider registries);

    /** Resolve a supported grid's sample from the authoritative cursor. */
    default String sample(ResourceType<?> type, ItemStack filter,
        ItemStack cursor, HolderLookup.Provider registries) {
        return type == resource(filter)
            ? sample(filter, cursor, registries)
            : sampleId(type, cursor);
    }

    /** Derive a sample for this filter's primary resource. */
    default String sample(ItemStack filter, ItemStack cursor,
        HolderLookup.Provider registries) {
        return sampleId(resource(filter), cursor);
    }

    private static String sampleId(ResourceType<?> type, ItemStack cursor) {
        if (cursor.isEmpty())
            return "";
        if (type == ResourceType.ITEMS)
            return net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(cursor.getItem()).toString();
        if (type == ResourceType.FLUIDS) {
            var fluid = net.neoforged.neoforge.fluids.FluidUtil
                .getFluidContained(cursor);
            return fluid
                .map(f -> net.minecraft.core.registries.BuiltInRegistries.FLUID
                    .getKey(f.getFluid()).toString())
                .orElse("");
        }
        return "";
    }

}
