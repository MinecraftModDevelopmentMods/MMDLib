package zone.moddev.mc.companion.test;

import java.util.HashMap;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

import zone.moddev.mc.companion.CompanionAddons;
import zone.moddev.mc.companion.CompanionMod;
import zone.moddev.mc.companion.ProcessorEntity;
import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.AutomationInventory;
import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.ItemDistribution;
import zone.moddev.mc.lib.api.capabilities.ItemStorage;
import zone.moddev.mc.lib.common.item.BasicFilterMenu;
import zone.moddev.mc.lib.gui.runtime.AddonRow;
import zone.moddev.mc.lib.gui.runtime.AddonSession;
import zone.moddev.mc.lib.gui.runtime.AutomationNetwork;
import zone.moddev.mc.lib.gui.runtime.MachineMenu;
import zone.moddev.mc.lib.gui.runtime.component.BuiltinMenuComponents;

@GameTestHolder(CompanionMod.ID)
@PrefixGameTestTemplate(false)
public final class AutomationRoleTests {
    @GameTest(template = "empty")
    public static void distributionPublishesAfterEveryDestinationIsReady(
        GameTestHelper h) {
        var first = new ItemStorage(2);
        var second = new ItemStorage(1);
        first.onChange(() -> {
            first.onChange(() -> {
            });
            h.assertTrue(second.getStackInSlot(0).is(Items.COAL),
                "Listener sees the complete batch");
            first.setStackInSlot(1, new ItemStack(Items.DIAMOND));
        });
        var plan = ItemDistribution.plan(
            java.util.List.of(new ItemStack(Items.STONE),
                new ItemStack(Items.COAL)),
            ItemDistribution.Destination.input(first, s -> s.is(Items.STONE)),
            ItemDistribution.Destination.output(second)).orElseThrow();
        h.assertTrue(
            plan.commit() && !plan.commit()
                && first.getStackInSlot(1).is(Items.DIAMOND),
            "No later slot write overwrites a listener change");
        h.succeed();
    }

    private static ProcessorEntity place(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        h.getLevel().setBlock(pos,
            CompanionMod.LOGISTICS.block.get().defaultBlockState(), 3);
        return (ProcessorEntity) h.getLevel().getBlockEntity(pos);
    }

    private static void require(boolean condition, String message) {
        if (!condition)
            throw new AssertionError(message);
    }

    @GameTest(template = "empty")
    public static void installedEditorExpiresWhenReplacedOrHidden(
        GameTestHelper h) {
        var inventory = place(h).automation;
        var row = new AddonRow(inventory, inventory.index("tank_0"));
        inventory.slots().setStackInSlot(row.slot(0),
            new ItemStack(Items.BRICK));
        var registries = h.getLevel().registryAccess();
        var first = row.open(0, 1).orElseThrow();
        var switchEditor = new AddonSession.Edit(1, "alternate", 0, "");
        require(
            first.apply(switchEditor, ItemStack.EMPTY, registries)
                && !first.active()
                && !first.apply(switchEditor, ItemStack.EMPTY, registries),
            "An accepted editor switch rejects queued edits using the old handle");
        var next = row.open(0, 2).orElseThrow();
        require(
            next.apply(new AddonSession.Edit(2, "fluid", 0, ""),
                ItemStack.EMPTY, registries) && next.active(),
            "An edit within the same editor keeps the handle");
        var provider = AddonCapabilities.configuration(row.stack(0));
        require(
            next.apply(new AddonSession.Edit(2, "samples", 0, "sample"),
                new ItemStack(Items.WATER_BUCKET), registries)
                && "minecraft:water".equals(provider.configuration(row.stack(0))
                    .getList("samples", Tag.TAG_STRING).getString(0)),
            "The fluid grid samples water from a bucket on an item filter");
        require(
            next.apply(new AddonSession.Edit(2, "samples", 0, "clear"),
                ItemStack.EMPTY, registries)
                && provider.configuration(row.stack(0))
                    .getList("samples", Tag.TAG_STRING).getString(0).isEmpty(),
            "The secondary resource grid also accepts clear");
        require(
            next.apply(new AddonSession.Edit(2, "locked", 0, ""),
                ItemStack.EMPTY, registries) && !next.active()
                && row.open(0, 3).isEmpty(),
            "An edit hiding configuration succeeds and closes the editor");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void heldEditorClosesOnChangedOrHiddenControls(
        GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        net.neoforged.neoforge.network.registration.NetworkRegistry
            .configureMockConnection(player.connection.getConnection());
        player.setItemInHand(hand, new ItemStack(Items.BRICK));
        BasicFilterMenu.openHeld(player, hand);
        var first = (BasicFilterMenu) player.containerMenu;
        require(
            first.clickMenuButton(player, 0) && !first.stillValid(player)
                && !first.clickMenuButton(player, 1),
            "A different sample resource invalidates queued buttons");
        player.closeContainer();
        BasicFilterMenu.openHeld(player, hand);
        var second = (BasicFilterMenu) player.containerMenu;
        require(
            second.clickMenuButton(player, 1) && !second.stillValid(player)
                && AddonCapabilities
                    .configuration(player.getItemInHand(hand)) == null,
            "An edit hiding its own controls commits before closing");
        player.closeContainer();
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fluidSampleWithoutAnItemHasAFluidPreview(
        GameTestHelper h) {
        var data = new net.minecraft.nbt.CompoundTag();
        var entries = new net.minecraft.nbt.ListTag();
        entries.add(net.minecraft.nbt.StringTag.valueOf("minecraft:water"));
        data.put("samples", entries);
        var samples = new FilterControl.Samples("samples", 1,
            ResourceType.FLUIDS) {
            @Override
            public ItemStack sampleDisplay(net.minecraft.nbt.CompoundTag config,
                int index) {
                return ItemStack.EMPTY;
            }
        };
        var fluid = samples.sampleFluid(data, 0);
        require(
            fluid.getFluid() == Fluids.WATER && samples.sampleTooltip(data, 0)
                .getFirst().equals(fluid.getHoverName()),
            "No bucket still shows the fluid and names it in the tooltip");
        require(
            new FilterControl.Samples("samples", 1, ResourceType.FLUIDS)
                .sampleDisplay(data, 0).is(Items.WATER_BUCKET),
            "Prefer the normal bucket when available");
        data.remove("samples");
        require(samples.sampleFluid(data, 0).isEmpty(),
            "A cleared sample has no fluid preview");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void directFilterHonoursSecondaryResource(GameTestHelper h) {
        var a = place(h).automation;
        int tank = a.index("tank_0");
        var filter = new ItemStack(Items.BRICK);
        require(a.slots()
            .insertItem(AutomationInventory.addonSlot(tank, 0), filter, false)
            .isEmpty(), "Multi-resource filter accepts the tank");
        require(
            !a.acceptsResource(tank, new FluidStack(Fluids.LAVA, 1000))
                && a.acceptsResource(tank, new FluidStack(Fluids.WATER, 1000)),
            "Direct filter applies its rule to the secondary resource");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void directFilterCoversOnlyItsInventory(GameTestHelper h) {
        var a = place(h).automation;
        var filter = new ItemStack(CompanionAddons.ITEM_FILTER.get());
        var rule = filter.getCapability(AddonCapabilities.FILTER);
        require(
            rule != null
                && filter.getCapability(AddonCapabilities.ADDON) == rule
                && filter.getCapability(AddonCapabilities.TRANSFER) == null,
            "Standalone filters register as passive add-ons");
        var childOnly = new ItemStack(Items.PAPER);
        require(!a.accepts(0, childOnly),
            "FILTER alone cannot enter the top row");
        var iron = new ItemStack(Items.IRON_INGOT);
        var coal = new ItemStack(Items.COAL);
        require(rule.edit(filter, "samples", 0, "sample", iron,
            h.getLevel().registryAccess()), "Configure an iron whitelist");
        require(
            a.slots().insertItem(0, filter, false).isEmpty()
                && !a.accepts(AutomationInventory.addonSlot(2, 0), filter)
                && !a.filterSupported(0, 0),
            "Only compatible groups accept it");
        require(
            a.acceptsResource(0, iron) && !a.acceptsResource(0, coal)
                && a.acceptsResource(1, coal),
            "Only this inventory is filtered");
        var puller = new ItemStack(CompanionAddons.PULLER.get());
        require(
            a.slots().insertItem(1, puller, false).isEmpty()
                && a.accepts(AutomationInventory.filterSlot(0, 1), childOnly)
                && a.accepts(2, filter.copy()) && !a.accepts(2, puller.copy()),
            "A direct filter leaves the transfer role free and a puller accepts child-only filters");
        long generation = a.generation(0, 0);
        long revision = a.revision(0, 0);
        require(
            a.edit(0, 0, generation, revision, "deny", 0, "", ItemStack.EMPTY,
                h.getLevel().registryAccess()) && a.acceptsResource(0, coal)
                && !a.acceptsResource(0, iron)
                && a.generation(0, 0) == generation,
            "An edit preserves the direct filter attachment and updates its rule");
        require(
            !a.edit(0, 0, generation, revision, "deny", 0, "", ItemStack.EMPTY,
                h.getLevel().registryAccess()),
            "Stale direct filter edit rejected");
        a.slots().extractItem(0, 1, false);
        require(a.acceptsResource(0, iron), "Removal restores access");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void duplicateRolesRejectedByStorageAndMenu(
        GameTestHelper h) {
        var machine = place(h);
        var a = machine.automation;
        var puller = new ItemStack(CompanionAddons.PULLER.get());
        require(a.slots().insertItem(0, puller.copy(), false).isEmpty(),
            "First puller installs");
        a.slots().setStackInSlot(4,
            new ItemStack(CompanionAddons.ITEM_FILTER.get()));
        for (boolean simulate : new boolean[]{true, false})
            require(
                a.slots().insertItem(1, puller.copy(), simulate)
                    .getCount() == 1,
                "Duplicate puller is refused, including simulation");
        try {
            a.slots().setStackInSlot(1, puller.copy());
            throw new AssertionError(
                "Direct assignment accepted a duplicate role");
        } catch (IllegalArgumentException expected) {
            require(a.addon(0, 1).isEmpty() && !a.filter(0, 0).isEmpty(),
                "Refusal leaves installed addon and filter intact");
        }
        require(a.accepts(0, puller),
            "Replacing the existing role in its own slot is allowed");

        // The menu's client snapshot must enforce the same rule using its own
        // synced contents.
        var client = new ItemStackHandler(a.slots().getSlots());
        client.setStackInSlot(0, puller.copy());
        require(
            !AutomationInventory.acceptsAddon(a.group(0), client, 1, puller),
            "Client prediction refuses duplicate roles");
        for (int group : new int[]{2, 3}) {
            int slot = AutomationInventory.addonSlot(group, 0);
            var pump = new ItemStack(CompanionAddons.INPUT_PUMP.get());
            require(a.slots().insertItem(slot, pump.copy(), false).isEmpty(),
                "Independent inventories may each have an input pump");
            require(!a.accepts(slot + 1, pump),
                "Only one input pump per inventory");
        }
        int energy = AutomationInventory.addonSlot(6, 0);
        require(
            a.accepts(energy, new ItemStack(Items.CHARCOAL))
                && !a.accepts(energy, new ItemStack(Items.FLINT)),
            "Energy accepts passive modules but no filter capability");
        a.slots().setStackInSlot(energy,
            new ItemStack(CompanionAddons.IMPORT_RELAY.get()));
        require(!a.filterSupported(6, 0)
            && !a.accepts(AutomationInventory.filterSlot(6, 0),
                new ItemStack(Items.FLINT)),
            "No energy filter attachment");
        a.slots().setStackInSlot(energy + 1,
            new ItemStack(CompanionAddons.EXPORT_RELAY.get()));
        require(
            !a.accepts(energy + 2,
                new ItemStack(CompanionAddons.IMPORT_RELAY.get()))
                && !a.accepts(energy + 2,
                    new ItemStack(CompanionAddons.EXPORT_RELAY.get())),
            "Input and output coexist, but neither role may be duplicated");

        var player = h.makeMockServerPlayerInLevel();
        player.setPos(machine.getBlockPos().getX(),
            machine.getBlockPos().getY(), machine.getBlockPos().getZ());
        var menu = new MachineMenu(71, player.getInventory(), machine);
        player.containerMenu = menu;
        menu.components().get(BuiltinMenuComponents.AUTOMATION).action(player,
            new AutomationNetwork.Action(71, menu.widgetSession(), 1, "select",
                0, -1, 0, 0, "", 0, ""));
        int destination = menu.components()
            .get(BuiltinMenuComponents.AUTOMATION).slotStart() + 1;
        menu.setCarried(puller.copy());
        menu.clicked(destination, 0, ClickType.PICKUP, player);
        require(
            menu.getCarried().is(puller.getItem()) && a.addon(0, 1).isEmpty(),
            "Cursor insertion refuses duplicate role");
        menu.setCarried(ItemStack.EMPTY);
        player.getInventory().setItem(0, puller.copy());
        menu.clicked(destination, 0, ClickType.SWAP, player);
        require(
            player.getInventory().getItem(0).is(puller.getItem())
                && a.addon(0, 1).isEmpty(),
            "Hotbar swap refuses duplicate role");
        // Keep the normal resource inventory full so shift-click only tests
        // addon destinations.
        machine.items.setStackInSlot(0, new ItemStack(Items.STONE, 64));
        var source = menu.slots.stream()
            .filter(s -> s.container == player.getInventory()
                && s.getContainerSlot() == 0)
            .findFirst().orElseThrow();
        menu.clicked(source.index, 0, ClickType.QUICK_MOVE, player);
        for (int c = 1; c < 4; c++)
            require(a.addon(0, c).isEmpty(),
                "Shift-click cannot add a second puller");
        require(player.getInventory().countItem(puller.getItem()) == 1,
            "Refused addon stays with player");
        player.containerMenu = player.inventoryMenu;
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unsupportedRelayRecoversOnceInEitherOrder(
        GameTestHelper h) {
        var a = place(h).automation;
        var registries = h.getLevel().registryAccess();
        var relay = CompanionAddons.IMPORT_RELAY.get();
        var player = h.makeMockServerPlayerInLevel();
        for (int bad = 0; bad < 2; bad++) {
            var saved = a.save(registries);
            var contents = saved.getCompound("groups")
                .getCompound(a.group(6).id())
                .getList("contents", Tag.TAG_COMPOUND);
            contents.set(bad, new ItemStack(Items.FLINT).save(registries));
            contents.set(1 - bad, new ItemStack(relay).save(registries));
            a.load(saved, registries);
            a.load(a.save(registries), registries);
            a.recover(player);
            a.recover(player);
            require(
                a.addon(6, bad).isEmpty() && a.addon(6, 1 - bad).is(relay)
                    && player.getInventory().countItem(Items.FLINT) == bad + 1
                    && player.getInventory().countItem(relay) == 0,
                "An unsupported filter cannot claim a role or recover twice");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void legacyDuplicateRolesRecoverWithoutLosingFilters(
        GameTestHelper h) {
        var machine = place(h);
        var a = machine.automation;
        a.slots().setStackInSlot(0,
            new ItemStack(CompanionAddons.PULLER.get()));
        a.slots().setStackInSlot(4,
            new ItemStack(CompanionAddons.ITEM_FILTER.get()));
        var saved = a.save(h.getLevel().registryAccess());
        var contents = saved.getCompound("groups").getCompound("input")
            .getList("contents", Tag.TAG_COMPOUND);
        contents.set(1, contents.getCompound(0).copy());
        contents.set(5, contents.getCompound(4).copy());
        a.load(saved, h.getLevel().registryAccess());
        require(
            !a.addon(0, 0).isEmpty() && a.addon(0, 1).isEmpty()
                && a.filter(0, 1).isEmpty(),
            "Reload keeps the first addon and detaches the duplicate pair");
        a.load(a.save(h.getLevel().registryAccess()),
            h.getLevel().registryAccess());
        var player = h.makeMockServerPlayerInLevel();
        a.recover(player);
        a.recover(player);
        require(
            player.getInventory().countItem(CompanionAddons.PULLER.get()) == 1
                && player.getInventory()
                    .countItem(CompanionAddons.ITEM_FILTER.get()) == 1,
            "Duplicate addon and filter survive save/reload and recover exactly once");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void breakingMachineDropsEveryAddonAndConfiguredFilterOnce(
        GameTestHelper h) {
        var machine = place(h);
        var a = machine.automation;
        var expected = new HashMap<Item, Integer>();
        Item[] modules = {CompanionAddons.PULLER.get(),
            CompanionAddons.PUSHER.get(), CompanionAddons.INPUT_PUMP.get(),
            CompanionAddons.INPUT_PUMP.get(), CompanionAddons.OUTPUT_PUMP.get(),
            CompanionAddons.OUTPUT_PUMP.get(),
            CompanionAddons.IMPORT_RELAY.get()};
        for (int g = 0; g < modules.length; g++) {
            a.slots().setStackInSlot(AutomationInventory.addonSlot(g, 0),
                new ItemStack(modules[g]));
            expected.merge(modules[g], 1, Integer::sum);
        }
        a.slots().setStackInSlot(AutomationInventory.addonSlot(6, 1),
            new ItemStack(CompanionAddons.EXPORT_RELAY.get()));
        expected.put(CompanionAddons.EXPORT_RELAY.get(), 1);
        // Include a detached filter still in recovery, not just currently
        // visible child slots.
        a.slots().setStackInSlot(4,
            new ItemStack(CompanionAddons.TAG_FILTER.get()));
        a.slots().setStackInSlot(0,
            new ItemStack(CompanionAddons.PULLER.get()));
        expected.put(CompanionAddons.TAG_FILTER.get(), 1);
        Item[] filters = {CompanionAddons.ITEM_FILTER.get(),
            CompanionAddons.LARGE_FILTER.get(),
            CompanionAddons.FLUID_FILTER.get()};
        for (int g = 0; g < filters.length; g++) {
            a.slots().setStackInSlot(AutomationInventory.filterSlot(g, 0),
                new ItemStack(filters[g]));
            expected.put(filters[g], 1);
        }
        require(a.edit(0, 0, a.generation(0, 0), a.revision(0, 0), "samples", 0,
            "sample", new ItemStack(Items.DIAMOND),
            h.getLevel().registryAccess()), "Configure installed filter");
        machine.items.setStackInSlot(0, new ItemStack(Items.DIAMOND, 3));
        a.transferState("input", 0).put("item",
            new ItemStack(Items.IRON_INGOT, 2)
                .save(h.getLevel().registryAccess()));
        expected.put(Items.DIAMOND, 3);
        expected.put(Items.IRON_INGOT, 2);
        h.getLevel().destroyBlock(machine.getBlockPos(), true);
        a.dropAll(payload -> {
            throw new AssertionError(
                "No non-item pending resources in this test");
        });
        var actual = new HashMap<Item, Integer>();
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class,
            new AABB(machine.getBlockPos()).inflate(2));
        for (var drop : drops)
            actual.merge(drop.getItem().getItem(), drop.getItem().getCount(),
                Integer::sum);
        for (var entry : expected.entrySet())
            require(
                Objects.equals(actual.get(entry.getKey()), entry.getValue()),
                "Exact break drops for " + entry.getKey());
        var filter = drops.stream().map(ItemEntity::getItem)
            .filter(s -> s.is(CompanionAddons.ITEM_FILTER.get())).findFirst()
            .orElseThrow();
        var provider = filter.getCapability(AddonCapabilities.FILTER);
        require(
            provider.matches(filter, new ItemStack(Items.DIAMOND),
                h.getLevel().registryAccess())
                && !provider.matches(filter, new ItemStack(Items.DIRT),
                    h.getLevel().registryAccess()),
            "Broken-out filter retains its configuration");
        for (int s = 0; s < a.slots().getSlots(); s++)
            require(a.slots().getStackInSlot(s).isEmpty(),
                "Dropped slots are cleared");
        h.succeed();
    }
}
