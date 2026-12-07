package zone.moddev.mc.lib.api.automation;

import net.minecraft.resources.ResourceLocation;

import net.neoforged.neoforge.capabilities.ItemCapability;

/**
 * Register providers through RegisterCapabilitiesEvent.registerItem, including
 * third-party items.
 */
public final class AddonCapabilities {
    public static final ItemCapability<InventoryAddon, Void> ADDON = ItemCapability
        .createVoid(ResourceLocation.parse("mmdlib:inventory_addon"),
            InventoryAddon.class);
    /**
     * Resource, direction and throughput, independent of installation location.
     * A transfer alone does not opt an item into adjacent inventory automation.
     */
    public static final ItemCapability<AddonSpec, Void> TRANSFER = ItemCapability
        .createVoid(ResourceLocation.parse("mmdlib:transfer"), AddonSpec.class);

    public static final ItemCapability<InventoryFilter, Void> FILTER = ItemCapability
        .createVoid(ResourceLocation.parse("mmdlib:inventory_filter"),
            InventoryFilter.class);

    public static final ItemCapability<ConfigurableAddon, Void> CONFIGURABLE = ItemCapability
        .createVoid(ResourceLocation.parse("mmdlib:configurable_addon"),
            ConfigurableAddon.class);

    /**
     * Explicit providers take precedence over the original filter editor
     * contract.
     */
    public static ConfigurableAddon configuration(
        net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty())
            return null;
        var provider = stack.getCapability(CONFIGURABLE);
        if (provider == null)
            provider = stack.getCapability(FILTER);
        return provider != null && provider.hasConfiguration(stack)
            ? provider
            : null;
    }

    private AddonCapabilities() {
    }
}
