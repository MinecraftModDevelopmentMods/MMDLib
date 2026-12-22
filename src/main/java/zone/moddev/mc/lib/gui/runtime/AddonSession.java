package zone.moddev.mc.lib.gui.runtime;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/** A live, menu-owned add-on editor. The cursor stays with the parent menu. */
public interface AddonSession {
    ItemStack editingAddon();
    /**
     * Stable until the attachment changes, including same-item replacements.
     */
    long addonIdentity();
    boolean addonPending();
    boolean submitAddon(String control, int entry, String value);
    void closeAddon();

    /**
     * Bounded transport for custom menus. An empty control closes the current
     * session.
     */
    record Edit(int handle, String control, int entry, String value) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC = StreamCodec
            .of((buf, edit) -> {
                buf.writeVarInt(edit.handle);
                buf.writeUtf(edit.control, 64);
                buf.writeVarInt(edit.entry);
                buf.writeUtf(edit.value, 256);
            }, buf -> new Edit(buf.readVarInt(), buf.readUtf(64),
                buf.readVarInt(), buf.readUtf(256)));
    }
}
