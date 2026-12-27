package zone.moddev.mc.lib.common.item;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.ConfigurableAddon;
import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.gui.layout.FilterPanelLayout;

public final class BasicFilterMenu extends AbstractContainerMenu {
    public static final int WIDTH = 158;
    public record Viewport(int height, int scroll, int maxScroll) {
        public static Viewport fit(int content, int screenHeight, int scroll) {
            // Reserve the header and inventory, plus four pixels of margin on
            // each side.
            int height = Math.min(content, Math.max(1, screenHeight - 125 - 8));
            int max = content - height;
            return new Viewport(height, Math.clamp(scroll, 0, max), max);
        }

        public int imageHeight() {
            return 125 + height;
        }
    }
    public final ResourceLocation editor;
    public final FilterControl controls;
    public final int contentHeight;
    record Action(String id, int index, String value) {
    }
    private final Layout opening;
    private boolean layoutChanged;

    record Layout(ResourceLocation editor, FilterControl controls,
        FilterPanelLayout panel, List<Action> actions) {
        static Layout resolve(ItemStack snapshot) {
            var layout = current(snapshot);
            if (layout == null)
                throw new IllegalArgumentException("No held editor");
            return layout;
        }

        static Layout current(ItemStack snapshot) {
            var provider = AddonCapabilities.configuration(snapshot);
            return provider == null
                ? null
                : create(provider.editorType(snapshot),
                    provider.controls(snapshot));
        }

        static Layout create(ResourceLocation editor, FilterControl controls) {
            var actions = new ArrayList<Action>();
            for (var control : FilterControl.flatten(controls)) {
                if (control instanceof FilterControl.Samples samples) {
                    for (int index = 0; index < samples.count(); index++) {
                        actions.add(new Action(control.id(), index, "sample"));
                        actions.add(new Action(control.id(), index, "clear"));
                    }
                } else if (control instanceof FilterControl.DyePalette) {
                    for (int index = 0; index < 16; index++)
                        actions.add(new Action(control.id(), index, ""));
                } else if (control instanceof FilterControl.Toggle)
                    actions.add(new Action(control.id(), 0, ""));
                else if (!(control instanceof FilterControl.Box))
                    throw new IllegalArgumentException(
                        "Unsupported held control " + control.id());
            }
            if (actions.size() > 128)
                throw new IllegalArgumentException(
                    "Too many held editor actions for " + editor);

            return new Layout(editor, controls,
                FilterPanelLayout.of(controls, WIDTH), List.copyOf(actions));
        }
    }
    private final SimpleContainer display = new SimpleContainer(1);
    private ItemStack held;
    private final int locked;

    public static void openHeld(ServerPlayer player, InteractionHand hand) {
        var held = player.getItemInHand(hand);
        int locked = hand == InteractionHand.MAIN_HAND
            ? player.getInventory().selected
            : 40;
        var snapshot = held.copy();
        Layout layout;
        try {
            layout = Layout.resolve(snapshot);
        } catch (IllegalArgumentException ex) {
            zone.moddev.mc.lib.MMDLib.LOGGER.warn(
                "Cannot open held editor for {}: {}", held.getItem(),
                ex.getMessage());
            return;
        }
        player
            .openMenu(
                new SimpleMenuProvider(
                    (id, inventory, viewer) -> new BasicFilterMenu(id,
                        inventory, locked, held, layout),
                    held.getHoverName()),
                buf -> {
                    buf.writeInt(locked);
                    ItemStack.STREAM_CODEC.encode(buf, snapshot);
                });
    }

    public static BasicFilterMenu client(int id, Inventory inventory,
        RegistryFriendlyByteBuf data) {
        return new BasicFilterMenu(id, inventory, data.readInt(), null,
            Layout.resolve(ItemStack.STREAM_CODEC.decode(data)));
    }

    private BasicFilterMenu(int id, Inventory inventory, int locked,
        ItemStack held, Layout layout) {
        super(zone.moddev.mc.lib.gui.runtime.ScreenRuntime.BASIC_ADDON.get(),
            id);
        this.held = held;
        this.editor = layout.editor();
        controls = layout.controls();
        opening = layout;
        contentHeight = layout.panel().height();
        this.locked = locked;
        // Only a synchronized preview. The actual add-on stays in its original
        // slot.
        if (held != null)
            display.setItem(0, held.copy());
        addSlot(new Slot(display, 0, 8, 6) {
            @Override
            public boolean mayPickup(Player player) {
                return false;
            }
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
        for (int i = 0; i < 36; i++)
            addSlot(new Slot(inventory, (i + 9) % 36, 8 + i % 9 * 18, 0));
        positionInventory(contentHeight);
    }

    /**
     * Client layout only. Slot indexes and inventory ownership never change.
     */
    public void positionInventory(int visibleHeight) {
        for (int i = 0; i < 36; i++)
            getSlot(i + 1).y = visibleHeight + (i < 27 ? 43 + i / 9 * 18 : 101);
    }

    public int button(FilterControl control, int entry, String value) {
        return opening.actions()
            .indexOf(new Action(control.id(), entry, value));
    }

    public ItemStack filter() {
        return display.getItem(0);
    }

    @Override
    public boolean stillValid(Player player) {
        return !layoutChanged && !player.isSpectator()
            && (held == null || !held.isEmpty()
                && player.getInventory().getItem(locked) == held);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (held == null || !stillValid(player) || button < 0
            || button >= opening.actions().size())
            return false;
        var provider = AddonCapabilities.configuration(held);
        var edit = opening.actions().get(button);
        if (provider == null || !editor.equals(provider.editorType(held))
            || !controls.equals(provider.controls(held))) {
            layoutChanged = true;
            return false;
        }
        var candidate = ConfigurableAddon.editedCopy(provider, held, edit.id(),
            edit.index(), edit.value(), getCarried(), player.registryAccess());
        if (candidate.isEmpty() || !stillValid(player))
            return false;
        // Never reinterpret queued button indexes against a different layout.
        try {
            // A valid edit may hide the editor altogether. Commit it and
            // invalidate the open menu just as for a changed control tree.
            layoutChanged = !opening.equals(Layout.current(candidate.copy()));
        } catch (IllegalArgumentException ex) {
            return false;
        }
        player.getInventory().setItem(locked, candidate);
        held = candidate;
        player.getInventory().setChanged();
        display.setItem(0, held.copy());
        broadcastChanges();
        return true;
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (slot == 0 || slot > 0 && slot < slots.size()
            && getSlot(slot).getContainerSlot() == locked)
            return;
        if (type == ClickType.SWAP && button == locked
            || type == ClickType.PICKUP_ALL)
            return;
        super.clicked(slot, button, type, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
