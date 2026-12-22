package zone.moddev.mc.lib.common.item;

import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.DeferredRegister;

import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.InventoryFilter;
import zone.moddev.mc.lib.api.automation.ResourceType;

public class BasicFilterItem extends Item implements InventoryFilter {
    static final String DENY = "deny", SAMPLES = "samples";
    protected BasicFilterItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    static void register(DeferredRegister.Items items, IEventBus bus) {
        var item = items.registerItem("basic_item_filter",
            BasicFilterItem::new);
        var fluid = items.registerItem("basic_fluid_filter",
            BasicFilterItem::new);
        bus.addListener((RegisterCapabilitiesEvent event) -> {
            for (var filter : List.of(item.get(), fluid.get())) {
                event.registerItem(AddonCapabilities.ADDON,
                    (stack, context) -> filter, filter);
                event.registerItem(AddonCapabilities.FILTER,
                    (stack, context) -> filter, filter);
                event.registerItem(AddonCapabilities.CONFIGURABLE,
                    (stack, context) -> filter, filter);
            }
        });
    }

    @Override
    public ResourceType<?> resource(ItemStack stack) {
        return samples(stack).resource();
    }
    @Override
    public ResourceLocation editorType(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(this);
    }
    public FilterControl.Samples samples(ItemStack stack) {
        return FilterControl.flatten(controls(stack)).stream()
            .filter(c -> SAMPLES.equals(c.id())
                && c instanceof FilterControl.Samples)
            .map(FilterControl.Samples.class::cast).findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "Missing samples in " + editorType(stack)));
    }

    @Override
    public boolean matches(ItemStack filter, Object value,
        HolderLookup.Provider registries) {
        var samples = samples(filter);
        String id;
        if (samples.resource() == ResourceType.ITEMS
            && value instanceof ItemStack item && !item.isEmpty())
            id = BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
        else if (samples.resource() == ResourceType.FLUIDS
            && value instanceof FluidStack fluid && !fluid.isEmpty())
            id = BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString();
        else
            return false;

        var config = configuration(filter);
        var entries = config.getList(SAMPLES, Tag.TAG_STRING);
        boolean deny = config.getBoolean(DENY);
        for (int i = 0; i < Math.min(entries.size(), samples.count()); i++)
            if (id.equals(entries.getString(i)))
                return !deny;
        return deny;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
        List<Component> lines, TooltipFlag flag) {
        lines.add(ruleLine(stack));
    }

    public Component ruleLine(ItemStack stack) {
        var config = configuration(stack);
        var entries = config.getList(SAMPLES, Tag.TAG_STRING);
        var samples = samples(stack);
        var names = Component.empty();
        for (int i = 0; i < Math.min(entries.size(), samples.count()); i++) {
            var id = ResourceLocation.tryParse(entries.getString(i));
            if (id == null)
                continue;
            Component name;
            if (samples.resource() == ResourceType.FLUIDS) {
                var fluid = new FluidStack(BuiltInRegistries.FLUID.get(id), 1);
                if (fluid.isEmpty())
                    continue;
                name = fluid.getHoverName();
            } else {
                var item = new ItemStack(BuiltInRegistries.ITEM.get(id));
                if (item.isEmpty())
                    continue;
                name = item.getHoverName();
            }
            if (!names.getSiblings().isEmpty())
                names.append(", ");
            names.append(name);
        }
        if (names.getSiblings().isEmpty())
            names.append("—");
        return Component.translatable(config.getBoolean(DENY)
            ? "mmdlib.filter.reject"
            : "mmdlib.filter.accept", names);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player,
        InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server && !player.isSpectator())
            BasicFilterMenu.openHeld(server, hand);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
