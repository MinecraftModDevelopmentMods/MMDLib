package zone.moddev.mc.lib.gui.runtime;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.AutomationInventory;
import zone.moddev.mc.lib.api.automation.ConfigurableAddon;

/**
 * Menu-owned row. Bind a new row on group change and discard the old editor.
 */
public record AddonRow(AutomationInventory inventory, int group) {
    public AddonRow {
        java.util.Objects.checkIndex(group, inventory.groups().size());
    }
    public int slot(int local) {
        return group * AutomationInventory.SLOTS_PER_GROUP + java.util.Objects
            .checkIndex(local, AutomationInventory.SLOTS_PER_GROUP);
    }
    public boolean visible(int local) {
        slot(local);
        return local < AutomationInventory.COLUMNS || inventory
            .filterSupported(group, local - AutomationInventory.COLUMNS);
    }
    public ItemStack stack(int local) {
        return visible(local)
            ? inventory.slots().getStackInSlot(slot(local))
            : ItemStack.EMPTY;
    }
    public ConfigurableAddon.Button button(int local) {
        var stack = stack(local);
        var provider = AddonCapabilities.configuration(stack);
        return provider == null ? null : provider.button(stack);
    }
    /** Open on the server and send the menu's unique handle to the client. */
    public java.util.Optional<Editor> open(int local, int handle) {
        return button(local) == null
            ? java.util.Optional.empty()
            : java.util.Optional.of(new Editor(local, handle));
    }
    public final class Editor {
        private final int local, column, handle;
        private final long generation;
        private long revision;
        private boolean closed;
        private Editor(int local, int handle) {
            this.local = local;
            this.handle = handle;
            column = local % AutomationInventory.COLUMNS;
            generation = inventory.generation(group, column);
            revision = inventory.revision(group, column);
        }
        public boolean active() {
            return !closed && generation == inventory.generation(group, column)
                && revision == inventory.revision(group, column)
                && visible(local);
        }
        public void close() {
            closed = true;
        }
        public boolean apply(AddonSession.Edit edit, ItemStack cursor,
            HolderLookup.Provider registries) {
            if (edit.handle() != handle || !active())
                return false;
            if (edit.control().isEmpty()) {
                close();
                return true;
            }
            if (!inventory.editAddon(group, local, generation, revision,
                edit.control(), edit.entry(), edit.value(), cursor, registries))
                return false;
            revision = inventory.revision(group, column);
            return true;
        }
    }
}
