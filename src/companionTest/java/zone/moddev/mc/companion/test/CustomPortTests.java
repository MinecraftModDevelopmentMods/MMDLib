package zone.moddev.mc.companion.test;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import zone.moddev.mc.companion.CompanionMod;
import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.AutomationInventory;
import zone.moddev.mc.lib.api.automation.InventoryAddon;
import zone.moddev.mc.lib.api.automation.ResourceGroup;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.SideConfig;
import zone.moddev.mc.lib.machine.definition.MachineDefinition;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;
import zone.moddev.mc.lib.machine.neoforge.MachinePortAdapters;
import zone.moddev.mc.lib.machine.neoforge.MachinePorts;

@EventBusSubscriber(modid = CompanionMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("mmdlib_companion")
@PrefixGameTestTemplate(false)
public final class CustomPortTests {
    public interface Gas {
        int fill(String gas, int amount, boolean simulate);
    }

    private static final ResourceType<Gas> GAS = ResourceType
        .register("mmdlib_companion:test_gas", Gas.class);
    private static final BlockCapability<Gas, Direction> CAP = BlockCapability
        .createSided(GAS.id(), Gas.class);

    @SubscribeEvent
    public static void register(FMLConstructModEvent event) {
        MachinePortAdapters.register(new MachinePortAdapters.Adapter<Gas>() {
            public ResourceType<Gas> type() {
                return GAS;
            }
            public BlockCapability<Gas, Direction> capability() {
                return CAP;
            }
            private ResourceGroup<Gas> tank(String id, int index) {
                return new ResourceGroup<>(id, Component.literal(id), 0xabcdef,
                    GAS, IoMode.INPUT, List.of(index), List.of(),
                    new SideConfig(IoMode.INPUT));
            }
            public List<ResourceGroup<Gas>> groups(
                MachineDefinition definition) {
                return definition.id().equals(CompanionMod.id("test/gas_ports"))
                    ? List.of(tank("gas_a", 0), tank("gas_b", 1))
                    : List.of();
            }
            public Gas view(DefinedMachineEntity owner,
                ResourceGroup<Gas> group, Direction side, Supplier<IoMode> mode,
                Predicate<Object> accepts) {
                // A private slot represents a one-unit tank for this test
                // adapter.
                int index = group.sourceId().equals("gas_a") ? 0 : 1;
                var storage = owner.items.inventory("backing");
                return (gas, amount, simulate) -> {
                    if (amount <= 0 || !mode.get().canInsert()
                        || !accepts.test(gas)
                        || !storage.getStackInSlot(index).isEmpty())
                        return 0;
                    if (!simulate)
                        storage.setStackInSlot(index,
                            new ItemStack(Items.GLASS_BOTTLE));
                    return 1;
                };
            }
            public Gas combine(List<Gas> views) {
                return (gas, amount, simulate) -> {
                    int filled = 0;
                    for (var view : views)
                        filled += view.fill(gas, amount - filled, simulate);
                    return filled;
                };
            }
        });
    }

    @SubscribeEvent
    public static void filter(RegisterCapabilitiesEvent event) {
        event.registerItem(AddonCapabilities.ADDON,
            (stack, context) -> new InventoryAddon() {
                public ResourceType<?> resource(ItemStack filter) {
                    return GAS;
                }
                public boolean acceptsResource(ItemStack filter, Object value,
                    HolderLookup.Provider registries) {
                    return "steam".equals(value);
                }
            }, Items.AMETHYST_SHARD);
    }

    @GameTest(template = "empty")
    public static void gasUsesLiveFilteredViews(GameTestHelper h) {
        var host = PortingHooksTests.place(h, "test/gas_ports");
        var level = h.getLevel();
        var pos = host.getBlockPos().above();
        var dock = level.getBlockState(pos);
        host.energy.setStored(100);
        var gas = level.getCapability(CAP, pos, Direction.UP);
        h.assertTrue(
            gas != null && level.getCapability(CAP, pos, Direction.DOWN) == null
                && level.getCapability(CAP, pos, null) == null
                && gas.fill("steam", 2, true) == 2,
            "Two tanks visible only on the declared side");
        var access = MachinePorts.at(level, pos);
        var inventory = access.inventory();
        int slot = AutomationInventory
            .addonSlot(inventory.index(access.groups().getFirst().id()), 0);
        h.assertTrue(
            inventory.slots()
                .insertItem(slot, new ItemStack(Items.AMETHYST_SHARD), false)
                .isEmpty() && gas.fill("air", 2, true) == 1,
            "The first tank rejects air immediately");
        host.energy.setStored(0);
        h.assertTrue(
            gas.fill("air", 2, true) == 0 && gas.fill("steam", 2, false) == 1,
            "The retained handler checks the condition and filter for simulation and execution");
        var backing = host.items.inventory("backing");
        h.assertTrue(
            backing.getStackInSlot(0).is(Items.GLASS_BOTTLE)
                && backing.getStackInSlot(1).isEmpty(),
            "Only the first tank changed");
        level.removeBlock(pos, false);
        host.energy.setStored(100);
        level.setBlockAndUpdate(pos, dock);
        var replacement = level.getCapability(CAP, pos, Direction.UP);
        h.assertTrue(
            gas.fill("air", 1, false) == 0 && replacement != null
                && replacement.fill("air", 1, false) == 1,
            "Reinstalling a dock cannot revive its old capability");
        h.succeed();
    }
}
