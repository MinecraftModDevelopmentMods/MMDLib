package zone.moddev.mc.lib.common.item;

import static zone.moddev.mc.lib.MMDLib.MODID;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.AddonSpec;
import zone.moddev.mc.lib.api.automation.InventoryAddon;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.gui.runtime.MachineMenu;

/**
 * Built-in automation items for machines and external transport integrations.
 */
public final class BasicTransferModules {
    private BasicTransferModules() {
    }
    public static final int INTERVAL = 20;
    public static final int ITEM_BATCH = 4, FLUID_BATCH = 250;
    public static final AddonSpec ITEM_PULLER = basic("basic_item_puller",
        ResourceType.ITEMS, IoMode.INPUT, ITEM_BATCH);
    public static final AddonSpec ITEM_PUSHER = basic("basic_item_pusher",
        ResourceType.ITEMS, IoMode.OUTPUT, ITEM_BATCH);
    public static final AddonSpec FLUID_PULLER = basic("basic_fluid_puller",
        ResourceType.FLUIDS, IoMode.INPUT, FLUID_BATCH);
    public static final AddonSpec FLUID_PUSHER = basic("basic_fluid_pusher",
        ResourceType.FLUIDS, IoMode.OUTPUT, FLUID_BATCH);
    private static final java.util.List<AddonSpec> MODULES = java.util.List
        .of(ITEM_PULLER, ITEM_PUSHER, FLUID_PULLER, FLUID_PUSHER);

    private static AddonSpec basic(String id, ResourceType<?> type,
        IoMode direction, int batch) {
        return new AddonSpec(ResourceLocation.fromNamespaceAndPath(MODID, id),
            type, direction, batch, INTERVAL, 0, true);
    }

    private static void filterTooltip(ItemTooltipEvent event) {
        var player = event.getEntity();
        var stack = event.getItemStack();
        if (player == null
            || !(player.containerMenu instanceof MachineMenu menu)
            || direction(stack) == IoMode.DISABLED)
            return;
        var filter = menu.attachedFilter(stack);
        if (filter.isEmpty()
            || filter.getCapability(AddonCapabilities.FILTER) == null)
            return;
        var lines = event.getToolTip();
        var details = new java.util.ArrayList<Component>();
        filter.getItem().appendHoverText(filter, Item.TooltipContext.EMPTY,
            details, TooltipFlag.Default.NORMAL);
        lines.addAll(Math.min(1, lines.size()), details);
    }

    public static void register(IEventBus bus) {
        var items = DeferredRegister.createItems(MODID);
        BasicFilterItem.register(items, bus);
        NeoForge.EVENT_BUS.addListener(BasicTransferModules::filterTooltip);
        for (var spec : MODULES) {
            var item = items.registerSimpleItem(spec.type().getPath());
            InventoryAddon addon = new InventoryAddon() {
                @Override
                public ResourceType<?> resource(ItemStack stack) {
                    return spec.resource();
                }
                @Override
                public boolean allowsParallel(ItemStack stack) {
                    return true;
                }
            };
            bus.addListener((
                net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) -> {
                event.registerItem(AddonCapabilities.TRANSFER,
                    (stack, context) -> spec, item.get());
                event.registerItem(AddonCapabilities.ADDON,
                    (stack, context) -> addon, item.get());
            });
        }
        items.register(bus);
    }

    static IoMode direction(ItemStack stack) {
        var spec = stack.getCapability(AddonCapabilities.TRANSFER);
        return spec != null && MODULES.contains(spec)
            ? spec.direction()
            : IoMode.DISABLED;
    }
}
