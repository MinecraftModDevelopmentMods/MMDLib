package zone.moddev.mc.companion.test;

import io.netty.buffer.Unpooled;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.companion.CompanionAddons;
import zone.moddev.mc.companion.ProcessorEntity;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.common.item.BasicFilterMenu;
import zone.moddev.mc.lib.gui.client.AddonDialog;
import zone.moddev.mc.lib.gui.client.MachineScreen;
import zone.moddev.mc.lib.gui.layout.AutomationLayout;
import zone.moddev.mc.lib.gui.model.containers.PlayerInventoryElement;
import zone.moddev.mc.lib.gui.runtime.ScreenRuntime;
import zone.moddev.mc.lib.gui.runtime.component.BuiltinMenuComponents;

/**
 * Real client/server round trips, screenshots and item-owned editor
 * transitions.
 */
final class AutomationClientSmoke {
    private static int stage;
    private static int compactHeight;

    private static void checkEditorKeys(Screen screen) {
        // Tab focuses the toggle without sending a configuration change.
        if (!screen.keyPressed(258, 0, 0) || !screen.keyReleased(258, 0, 0))
            throw new AssertionError(
                "Focused filter missed Tab press or release in "
                    + screen.getClass().getSimpleName());
    }

    private static void checkHeldEditorKeys(MachineScreen parent,
        ItemStack stack) {
        var client = Minecraft.getInstance();
        var inventory = client.player.getInventory();
        var data = new RegistryFriendlyByteBuf(Unpooled.buffer(),
            client.level.registryAccess());
        try {
            data.writeInt(inventory.selected);
            ItemStack.STREAM_CODEC.encode(data, stack);
            var menu = BasicFilterMenu.client(0, inventory, data);
            menu.getSlot(0).set(stack.copy());
            var screen = MenuScreens
                .getScreenFactory(ScreenRuntime.BASIC_ADDON.get()).orElseThrow()
                .create(menu, inventory, stack.getHoverName());
            screen.init(client, parent.width, parent.height);
            try {
                checkEditorKeys(screen);
                // Recipe viewers restore the original screen and menu.
                screen.removed();
                screen.init(client, parent.width, parent.height);
                checkEditorKeys(screen);
                // Click the inventory label without sending a slot packet.
                var container = (AbstractContainerScreen<?>) screen;
                int x = container.getGuiLeft() + 12;
                int y = container.getGuiTop() + menu.getSlot(1).y - 8;
                screen.mouseClicked(x, y, 0);
                screen.mouseReleased(x, y, 0);
                if (screen.keyReleased(258, 0, 0))
                    throw new AssertionError(
                        "Inventory click left the held filter focused");
            } finally {
                screen.removed();
            }
        } finally {
            data.release();
        }
    }

    private static zone.moddev.mc.lib.gui.layout.Rect automationBounds(
        MachineScreen screen) {
        return screen.exclusions().stream()
            .filter(rect -> rect.x() >= screen.panelBounds().right()
                && rect.width() > 22)
            .findFirst().orElseThrow();
    }

    private static void toggleFilter(MachineScreen screen) {
        var drawer = automationBounds(screen);
        var toggle = AutomationLayout.filterToggle(0).offset(drawer.x(),
            drawer.y());
        if (!screen.mouseClicked(toggle.x() + toggle.width() / 2,
            toggle.y() + toggle.height() / 2, 0))
            throw new AssertionError("Filter toggle bar accepts clicks");
    }

    static boolean renderTooltipCapture(MachineScreen screen,
        GuiGraphics graphics, float partial) {
        if (stage == 2 && !screen.getMenu().components()
            .get(BuiltinMenuComponents.AUTOMATION).filter(0, 0).isEmpty()) {
            var slot = screen.getMenu().slots.get(screen.getMenu().components()
                .get(BuiltinMenuComponents.AUTOMATION).slotStart()
                + zone.moddev.mc.lib.api.automation.AutomationInventory
                    .filterSlot(0, 0));
            screen.render(graphics, screen.guiLeft() + slot.x + 6,
                screen.guiTop() + slot.y + 6, partial);
            return true;
        }
        if (stage != 8 || !screen.getMenu().components()
            .get(BuiltinMenuComponents.AUTOMATION).open())
            return false;
        var drawer = automationBounds(screen);
        screen.renderWithTooltip(graphics, drawer.x() + 81, drawer.y() + 52,
            partial);
        return true;
    }

    static boolean run(MachineScreen screen) {
        var mc = Minecraft.getInstance();
        var menu = screen.getMenu();
        var a = menu.components().get(BuiltinMenuComponents.AUTOMATION);
        if (screen.guiLeft() != (screen.width - screen.layout.panel().width())
            / 2
            || screen
                .guiTop() != (screen.height - screen.layout.panel().height())
                    / 2)
            throw new AssertionError(
                "Drawers must never move the centred main panel");
        if (a.pending())
            return false;
        if (stage == 0) {
            if (a.inventory.groups().size() != 7)
                throw new AssertionError("Seven colour selectors");
            var info = (zone.moddev.mc.lib.gui.model.elements.PopoutElement) menu.bound
                .screen().find("info").orElseThrow();
            if (info.edge() != zone.moddev.mc.lib.gui.model.Edge.LEFT)
                throw new AssertionError("Information stays on the left");
            var colours = screen.layout.region(PlayerInventoryElement.TOOLBAR)
                .orElseThrow();
            if (!screen.mouseClicked(screen.guiLeft() + colours.x() + 3,
                screen.guiTop() + colours.y() + 3, 0))
                throw new AssertionError(
                    "Inventory colour bar opens the first displayed inventory");
            for (int tick = 0; tick < 99; tick++)
                a.tick();
            if (!a.pending())
                throw new AssertionError(
                    "Automation remains pending before timeout");
            a.tick();
            if (a.pending())
                throw new AssertionError(
                    "Automation timeout unlocks without resync");
            stage++;
            return false;
        }
        if (stage == 1) {
            if (!a.open())
                throw new AssertionError("Colour opens drawer");
            if (a.selected() != 2)
                throw new AssertionError(
                    "Leftmost tank appears before item inventories");
            var drawer = automationBounds(screen);
            var info = menu.bound.screen().find("info").orElseThrow();
            if (drawer.y() != screen.bounds(info).y())
                throw new AssertionError(
                    "Information and configuration drawers must align at the top");
            compactHeight = drawer.height();
            if (compactHeight >= screen.panelBounds().height())
                throw new AssertionError(
                    "The configuration drawer should fit its controls, not the main panel height");
            Screenshot.grab(mc.gameDirectory, "automation-seven-colours.png",
                mc.getMainRenderTarget(), m -> {
                });
            a.send("select", 0, -1, "", 0, "");
            mc.getSingleplayerServer().execute(() -> {
                var player = mc.getSingleplayerServer().getPlayerList()
                    .getPlayers().getFirst();
                var machine = (ProcessorEntity) player.serverLevel()
                    .getBlockEntity(menu.blockEntity.getBlockPos());
                machine.automation.slots().setStackInSlot(0,
                    new ItemStack(CompanionAddons.PULLER.get()));
                machine.automation.slots().setStackInSlot(4,
                    new ItemStack(CompanionAddons.LARGE_FILTER.get()));
                player.containerMenu.broadcastChanges();
            });
            stage++;
            return false;
        }
        if (stage == 2) {
            if (a.filter(0, 0).isEmpty())
                return false;
            Screenshot.grab(mc.gameDirectory, "automation-filter-collapsed.png",
                mc.getMainRenderTarget(), m -> {
                });
            toggleFilter(screen);
            stage++;
            return false;
        }
        if (stage == 3) {
            if (a
                .editor() != zone.moddev.mc.lib.api.automation.AutomationInventory.COLUMNS)
                throw new AssertionError("Filter editor opens");
            var popup = screen.addonBounds().orElseThrow();
            var inventory = screen.layout
                .region(PlayerInventoryElement.INVENTORY).orElseThrow();
            if (!screen.exclusions().contains(popup)
                || popup.bottom() > screen.guiTop() + inventory.y()
                || popup.right() > screen.panelBounds().right())
                throw new AssertionError(
                    "Filter floats over the panel and leaves player slots clear");
            var probe = new MachineScreen(menu, mc.player.getInventory(),
                screen.getTitle()) {
                boolean dropped;

                @Override
                protected void slotClicked(
                    net.minecraft.world.inventory.Slot slot, int index,
                    int button, net.minecraft.world.inventory.ClickType type) {
                    dropped |= index == -999;
                }
            };
            probe.init(mc, screen.width, 480);
            var tall = probe.addonBounds().orElseThrow();
            if (tall.y() >= probe.guiTop())
                throw new AssertionError(
                    "Expected the tall filter to extend above the panel");
            var carried = menu.getCarried();
            try {
                menu.setCarried(
                    new ItemStack(net.minecraft.world.item.Items.STONE));
                var drawer = automationBounds(probe);
                if (!probe.mouseClicked(drawer.right() - 2, drawer.bottom() - 2,
                    0))
                    throw new AssertionError(
                        "Expected a consumed drawer press");
                probe.mouseReleased(0, 0, 0);
                if (probe.dropped)
                    throw new AssertionError(
                        "Drawer release dropped the carried item");
                probe.mouseClicked(tall.x() + 3, tall.y() + 1, 0);
                probe.mouseClicked(tall.x() + 3, tall.y() + 1, 1);
                probe.mouseReleased(0, 0, 1);
                probe.mouseReleased(0, 0, 0);
                if (probe.dropped)
                    throw new AssertionError(
                        "Overlapping dialog presses lost their releases");
                probe.mouseClicked(probe.guiLeft() + 2,
                    probe.panelBounds().bottom() - 2, 0);
                probe.mouseReleased(tall.x() + 3, tall.y() + 1, 0);
                if (probe.dropped)
                    throw new AssertionError(
                        "Releasing on the filter dropped the carried item");
                probe.mouseClicked(probe.guiLeft() + 2,
                    probe.panelBounds().bottom() - 2, 0);
                probe.mouseReleased(0, 0, 0);
                if (!probe.dropped)
                    throw new AssertionError(
                        "Releasing outside the UI should still drop items");
            } finally {
                menu.setCarried(carried);
            }
            Screenshot.grab(mc.gameDirectory, "automation-filter-grid.png",
                mc.getMainRenderTarget(), m -> {
                });
            screen.resize(mc, screen.width, 360);
            var limited = screen.addonBounds().orElseThrow();
            if (!screen.mouseScrolled(limited.x() + 40, limited.bottom() - 12,
                0, -2))
                throw new AssertionError(
                    "The filter dialog handles its own scroll");
            a.submitAddon("deny", 0, "");
            stage++;
            return false;
        }
        if (stage == 4) {
            Screenshot.grab(mc.gameDirectory,
                "automation-filter-constrained.png", mc.getMainRenderTarget(),
                m -> {
                });
            screen.resize(mc, mc.getWindow().getGuiScaledWidth(),
                mc.getWindow().getGuiScaledHeight());
            var provider = a.filter(0, 0).getCapability(
                zone.moddev.mc.lib.api.automation.AddonCapabilities.FILTER);
            if (!provider.configuration(a.filter(0, 0)).getBoolean("deny"))
                throw new AssertionError("Filter toggle synced");
            mc.getSingleplayerServer().execute(() -> {
                var player = mc.getSingleplayerServer().getPlayerList()
                    .getPlayers().getFirst();
                var machine = (ProcessorEntity) player.serverLevel()
                    .getBlockEntity(menu.blockEntity.getBlockPos());
                machine.automation.slots().setStackInSlot(4,
                    new ItemStack(CompanionAddons.TAG_FILTER.get()));
                player.containerMenu.broadcastChanges();
            });
            stage++;
            return false;
        }
        if (stage == 5) {
            if (!a.filter(0, 0).is(CompanionAddons.TAG_FILTER.get())
                || a.editor() != -1)
                return false;
            toggleFilter(screen);
            stage++;
            return false;
        }
        if (stage == 6) {
            if (automationBounds(screen).height() >= screen.panelBounds()
                .height())
                throw new AssertionError(
                    "A smaller filter should shrink the drawer to its content");
            Screenshot.grab(mc.gameDirectory, "automation-filter-tag.png",
                mc.getMainRenderTarget(), m -> {
                });
            a.send("select", 6, -1, "", 0, "");
            mc.getSingleplayerServer().execute(() -> {
                var player = mc.getSingleplayerServer().getPlayerList()
                    .getPlayers().getFirst();
                var machine = (ProcessorEntity) player.serverLevel()
                    .getBlockEntity(menu.blockEntity.getBlockPos());
                var sides = machine.automation.group(6).sides();
                sides.set(RelativeFace.FRONT, IoMode.INPUT);
                sides.set(RelativeFace.LEFT, IoMode.OUTPUT);
                sides.set(RelativeFace.RIGHT, IoMode.BOTH);
                sides.set(RelativeFace.BOTTOM, IoMode.DISABLED);
                sides.set(RelativeFace.TOP, IoMode.DISABLED);
                sides.set(RelativeFace.BACK, IoMode.OUTPUT);
                player.containerMenu.broadcastChanges();
            });
            stage++;
            return false;
        }
        if (stage == 7) {
            if (a.mode(6, RelativeFace.BOTTOM.ordinal()) != IoMode.DISABLED
                || a.mode(6, RelativeFace.RIGHT.ordinal()) != IoMode.BOTH)
                return false;
            if (a.selected() != 6 || a.editor() != -1)
                throw new AssertionError("Selection closes old editor");
            if (automationBounds(screen).height() != compactHeight)
                throw new AssertionError(
                    "Changing inventory should restore the compact drawer height");
            Screenshot.grab(mc.gameDirectory, "automation-energy.png",
                mc.getMainRenderTarget(), m -> {
                });
            Screenshot.grab(mc.gameDirectory, "automation-side-colours.png",
                mc.getMainRenderTarget(), m -> {
                });
            stage++;
            return false;
        }
        if (stage == 8) {
            Screenshot.grab(mc.gameDirectory, "automation-side-tooltip.png",
                mc.getMainRenderTarget(), m -> {
                });
            a.send("close", 6, -1, "", 0, "");
            stage++;
            return false;
        }
        if (stage == 9) {
            mc.getSingleplayerServer().execute(() -> {
                var player = mc.getSingleplayerServer().getPlayerList()
                    .getPlayers().getFirst();
                var machine = (ProcessorEntity) player.serverLevel()
                    .getBlockEntity(menu.blockEntity.getBlockPos());
                var filter = new ItemStack(CompanionAddons.ITEM_FILTER.get());
                var provider = filter.getCapability(
                    zone.moddev.mc.lib.api.automation.AddonCapabilities.FILTER);
                var config = provider.configuration(filter);
                var entries = new net.minecraft.nbt.ListTag();
                for (String item : new String[]{"minecraft:diamond",
                    "minecraft:dirt", "minecraft:water_bucket",
                    "minecraft:glass"})
                    entries.add(net.minecraft.nbt.StringTag.valueOf(item));
                config.put("samples", entries);
                provider.configure(filter, config);
                machine.automation.slots().setStackInSlot(1, filter);
                player.containerMenu.broadcastChanges();
            });
            a.send("select", 0, -1, "", 0, "");
            stage++;
            return false;
        }
        if (stage == 10) {
            if (!a.addon(0, 1).is(CompanionAddons.ITEM_FILTER.get()))
                return false;
            var drawer = automationBounds(screen);
            var button = AddonDialog.buttonBelow(AutomationLayout.addon(1))
                .offset(drawer.x(), drawer.y());
            if (!screen.mouseClicked(button.x() + 4, button.y() + 4, 0))
                throw new AssertionError(
                    "A direct filter has a configuration button");
            stage++;
            return false;
        }
        if (stage == 11) {
            var provider = a.addon(0, 1).getCapability(
                zone.moddev.mc.lib.api.automation.AddonCapabilities.FILTER);
            var samples = zone.moddev.mc.lib.api.automation.FilterControl
                .flatten(provider.controls(a.addon(0, 1))).stream()
                .filter(
                    c -> c instanceof zone.moddev.mc.lib.api.automation.FilterControl.Samples)
                .map(
                    c -> (zone.moddev.mc.lib.api.automation.FilterControl.Samples) c)
                .findFirst().orElseThrow();
            if (samples.count() != 8)
                throw new AssertionError(
                    "Basic filter has two rows of four ghost cells");
            Screenshot.grab(mc.gameDirectory, "automation-filter-whitelist.png",
                mc.getMainRenderTarget(), m -> {
                });
            var popup = screen.addonBounds().orElseThrow();
            checkEditorKeys(screen);
            checkHeldEditorKeys(screen, a.addon(0, 1));
            if (!screen.mouseClicked(popup.x() + 12, popup.y() + 31, 0))
                throw new AssertionError("Mode toggle accepts clicks");
            stage++;
            return false;
        }
        if (stage == 12) {
            var provider = a.addon(0, 1).getCapability(
                zone.moddev.mc.lib.api.automation.AddonCapabilities.FILTER);
            if (!provider.configuration(a.addon(0, 1)).getBoolean("deny"))
                throw new AssertionError(
                    "Mode toggle changes whitelist to blacklist without collapsing editor");
            Screenshot.grab(mc.gameDirectory, "automation-filter-blacklist.png",
                mc.getMainRenderTarget(), m -> {
                });
            var popup = screen.addonBounds().orElseThrow();
            screen.mouseClicked(popup.right() - 22, popup.y() + 11, 0);
            // Exercise the same live session before the collapse reply arrives.
            // Intercept the local exit so the smoke can still verify that
            // reply.
            var probe = new MachineScreen(menu, mc.player.getInventory(),
                screen.getTitle()) {
                boolean closed;

                @Override
                public void onClose() {
                    closed = true;
                }
            };
            probe.init(mc, screen.width, screen.height);
            if (!a.pending() || probe.addonBounds().isEmpty()
                || !probe.keyPressed(256, 0, 0) || !probe.closed)
                throw new AssertionError(
                    "Escape exits while an add-on close is pending");
            stage++;
            return false;
        }
        if (stage == 13) {
            if (!a.open() || a.selected() != 0 || a.editor() != -1
                || screen.addonBounds().isPresent())
                throw new AssertionError("Back only closes the filter dialog");
            a.send("close", 0, -1, "", 0, "");
            stage++;
            return false;
        }
        return true;
    }
}
