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
import zone.moddev.mc.lib.gui.load.AddonEditors;

public final class BasicFilterMenu extends AbstractContainerMenu {
    public static final int WIDTH = 158;
    public final ResourceLocation editor;
    public final FilterControl controls;
    public final int contentHeight;
    private record Action(String id, int index, String value) {
    }
    private final List<Action> actions = new ArrayList<>();
    private final SimpleContainer display = new SimpleContainer(1);
    private ItemStack held;
    private final int locked;

    public static void openHeld(ServerPlayer player, InteractionHand hand) {
        var held = player.getItemInHand(hand);
        int locked = hand == InteractionHand.MAIN_HAND
            ? player.getInventory().selected
            : 40;
        var provider = AddonCapabilities.configuration(held);
        if (provider == null)
            return;
        var editor = provider.editorType(held);
        player.openMenu(
            new SimpleMenuProvider(
                (id, inventory, viewer) -> new BasicFilterMenu(id, inventory,
                    locked, held, editor),
                held.getHoverName()),
            buf -> buf.writeInt(locked).writeResourceLocation(editor));
    }

    public static BasicFilterMenu client(int id, Inventory inventory,
        RegistryFriendlyByteBuf data) {
        return new BasicFilterMenu(id, inventory, data.readInt(), null,
            data.readResourceLocation());
    }

    private BasicFilterMenu(int id, Inventory inventory, int locked,
        ItemStack held, ResourceLocation editor) {
        super(zone.moddev.mc.lib.gui.runtime.ScreenRuntime.BASIC_ADDON.get(),
            id);
        this.held = held;
        this.editor = editor;
        controls = AddonEditors.require(editor).root();
        contentHeight = FilterPanelLayout.of(controls, WIDTH).height();
        // Both sides derive the same bounded button table. No arbitrary NBT or
        // sample IDs travel from the client.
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
        }
        if (actions.size() > 128)
            throw new IllegalArgumentException(
                "Too many held editor actions for " + editor);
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
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(inventory, 9 + row * 9 + col, 8 + col * 18,
                    43 + contentHeight + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(
                new Slot(inventory, col, 8 + col * 18, 101 + contentHeight));
    }

    public int button(FilterControl control, int entry, String value) {
        return actions.indexOf(new Action(control.id(), entry, value));
    }

    public ItemStack filter() {
        return display.getItem(0);
    }

    @Override
    public boolean stillValid(Player player) {
        return !player.isSpectator() && (held == null || !held.isEmpty()
            && player.getInventory().getItem(locked) == held);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (held == null || !stillValid(player) || button < 0
            || button >= actions.size())
            return false;
        var provider = AddonCapabilities.configuration(held);
        var edit = actions.get(button);
        if (provider == null || !editor.equals(provider.editorType(held)))
            return false;
        var candidate = ConfigurableAddon.editedCopy(provider, held, edit.id(),
            edit.index(), edit.value(), getCarried(), player.registryAccess());
        var next = AddonCapabilities.configuration(candidate);
        if (next == null || !editor.equals(next.editorType(candidate))
            || !stillValid(player))
            return false;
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
