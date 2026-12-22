package zone.moddev.mc.companion.test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluids;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import zone.moddev.mc.companion.CompanionMod;
import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.AddonSpec;
import zone.moddev.mc.lib.api.automation.AutomationInventory;
import zone.moddev.mc.lib.api.automation.AutomationTransfers;
import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.InventoryFilter;
import zone.moddev.mc.lib.api.automation.ResourceGroup;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.IoMode;

/**
 * Test-only counters prove steady-state work is skipped and invalidation is
 * observed.
 */
@EventBusSubscriber(modid = CompanionMod.ID, bus = EventBusSubscriber.Bus.MOD)
public final class TestAutomationCapabilities {
    public static final BlockCapability<IItemHandler, Direction> ITEMS = BlockCapability
        .createSided(
            ResourceLocation.parse("mmdlib_companion:test_counted_items"),
            IItemHandler.class);
    public static final Map<BlockPos, Integer> LOOKUPS = new HashMap<>();
    public static final AtomicInteger SPECIFICATIONS = new AtomicInteger();

    static final class UnavailableEndpoint extends EnergyStorage
        implements AutomationTransfers.Endpoint {
        int attempts;

        UnavailableEndpoint() {
            super(64);
        }

        @Override
        public Object view(AutomationInventory inventory, int group, int column,
            boolean input) {
            attempts++;
            return null;
        }
    }

    @SubscribeEvent
    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.EnergyStorage.BLOCK,
            (level, pos, state, entity, side) -> new UnavailableEndpoint(),
            Blocks.WAXED_COPPER_BLOCK);
        event.registerBlockEntity(ITEMS, BlockEntityType.CHEST,
            (chest, side) -> {
                LOOKUPS.merge(chest.getBlockPos(), 1, Integer::sum);
                return new ItemStackHandler(1);
            });
        var spec = new AddonSpec(
            ResourceLocation.parse("mmdlib_companion:test_puller"),
            ResourceType.ITEMS, IoMode.INPUT, 8, 20, 4, false);
        event.registerItem(AddonCapabilities.TRANSFER, (stack, context) -> spec,
            Items.BLAZE_ROD);
        event.registerItem(AddonCapabilities.ADDON, (stack, context) -> {
            SPECIFICATIONS.incrementAndGet();
            return item -> spec.resource();
        }, Items.BLAZE_ROD);
        event.registerItem(AddonCapabilities.ADDON,
            (stack, context) -> item -> ResourceType.ENERGY, Items.FLINT,
            Items.CHARCOAL);
        event.registerItem(AddonCapabilities.FILTER,
            (stack,
                context) -> zone.moddev.mc.companion.CompanionAddons.ITEM_FILTER
                    .get().getDefaultInstance()
                    .getCapability(AddonCapabilities.FILTER),
            Items.FLINT);
        var legacyRelay = new AddonSpec(
            ResourceLocation.parse("mmdlib_companion:legacy_relay"),
            ResourceType.ENERGY, IoMode.INPUT, 100, 1, 0, false);
        event.registerItem(AddonCapabilities.TRANSFER,
            (stack, context) -> legacyRelay, Items.FLINT);
        var exporter = new AddonSpec(
            ResourceLocation.parse("mmdlib_companion:paid_export"),
            ResourceType.ENERGY, IoMode.OUTPUT, 64, 1, 1, false);
        event.registerItem(AddonCapabilities.TRANSFER,
            (stack, context) -> exporter, Items.QUARTZ);
        event.registerItem(AddonCapabilities.ADDON,
            (stack, context) -> item -> ResourceType.ENERGY, Items.QUARTZ);
        var multi = new InventoryFilter() {
            public ResourceType<?> resource(ItemStack stack) {
                return ResourceType.ITEMS;
            }
            public boolean accepts(ItemStack stack, ResourceGroup<?> group) {
                return supportsResource(stack, group.type());
            }
            public boolean supportsResource(ItemStack stack,
                ResourceType<?> type) {
                return type == ResourceType.ITEMS
                    || type == ResourceType.FLUIDS;
            }
            public boolean matches(ItemStack stack, Object value,
                HolderLookup.Provider registries) {
                return !(value instanceof FluidStack fluid
                    && fluid.is(Fluids.LAVA));
            }
            public ResourceLocation editorType(ItemStack stack) {
                return ResourceLocation
                    .parse(configuration(stack).getBoolean("alternate")
                        ? "mmdlib_companion:alternate"
                        : "mmdlib_companion:multi");
            }
            public boolean hasConfiguration(ItemStack stack) {
                return !configuration(stack).getBoolean("locked");
            }
            public FilterControl controls(ItemStack stack) {
                var type = configuration(stack).getBoolean("fluid")
                    ? ResourceType.FLUIDS
                    : ResourceType.ITEMS;
                var icon = editorType(stack);
                var label = net.minecraft.network.chat.Component.empty();
                return new FilterControl.Box("row", true,
                    java.util.List.of(
                        new FilterControl.Toggle("fluid", icon, label),
                        new FilterControl.Toggle("locked", icon, label),
                        new FilterControl.Samples("samples", 1, type),
                        new FilterControl.Toggle("alternate", icon, label)));
            }
        };
        event.registerItem(AddonCapabilities.ADDON, (stack, context) -> multi,
            Items.BRICK);
        event.registerItem(AddonCapabilities.FILTER, (stack, context) -> multi,
            Items.BRICK);
        // This fixture deliberately exposes only the child-slot capability.
        event.registerItem(AddonCapabilities.FILTER,
            (stack,
                context) -> zone.moddev.mc.companion.CompanionAddons.ITEM_FILTER
                    .get().getDefaultInstance()
                    .getCapability(AddonCapabilities.FILTER),
            Items.PAPER);
    }
}
