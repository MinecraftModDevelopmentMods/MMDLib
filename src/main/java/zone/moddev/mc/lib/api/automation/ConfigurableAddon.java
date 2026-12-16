package zone.moddev.mc.lib.api.automation;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Common, server-safe configuration for any installed add-on or attachment.
 * Providers are stateless. Configuration and button appearance are per stack.
 */
public interface ConfigurableAddon {
    /** Opaque ARGB, or zero for the standard button style. */
    record Button(int colour, net.minecraft.network.chat.Component tooltip) {
    }

    /**
     * Return a staged edit, or EMPTY on rejection. Neither input is passed to
     * the editor.
     */
    static ItemStack editedCopy(ConfigurableAddon provider, ItemStack original,
        String id, int index, String value, ItemStack cursor,
        HolderLookup.Provider registries) {
        var candidate = original.copy();
        if (original.isEmpty()
            || !provider.edit(candidate, id, index, value, cursor.copy(),
                registries)
            || candidate.getCount() != original.getCount()
            || !candidate.is(original.getItem()))
            return ItemStack.EMPTY;
        return candidate;
    }

    default boolean hasConfiguration(ItemStack stack) {
        return true;
    }

    default Button button(ItemStack stack) {
        return new Button(0, net.minecraft.network.chat.Component
            .translatable("screen.mmdlib.automation.configure"));
    }

    /**
     * Change this identifier when a different editor should replace an open
     * one.
     */
    ResourceLocation editorType(ItemStack stack);

    /**
     * By default the editor type names a shared mmdlib/addon_editor XML
     * fragment.
     */
    default FilterControl controls(ItemStack stack) {
        return zone.moddev.mc.lib.gui.load.AddonEditors
            .require(editorType(stack)).root();
    }

    default String storageKey() {
        return "mmdlib_addon";
    }

    default CompoundTag configuration(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
            .copyTag().getCompound(storageKey());
    }

    default void configure(ItemStack stack, CompoundTag configuration) {
        var data = stack
            .getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
            .copyTag();
        data.put(storageKey(), configuration.copy());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
    }

    /**
     * Validate the whole candidate before the host atomically replaces its
     * installed stack.
     */
    default boolean validate(ItemStack stack, CompoundTag candidate,
        HolderLookup.Provider registries) {
        return true;
    }

    /**
     * Standard controls; providers can further constrain the proposed
     * configuration.
     */
    default boolean edit(ItemStack copy, String id, int index, String value,
        ItemStack cursor, HolderLookup.Provider registries) {
        var control = FilterControl.flatten(controls(copy)).stream()
            .filter(c -> c.id().equals(id)).findFirst().orElse(null);
        var config = configuration(copy);
        if (control == null || !control.edit(new FilterControl.Edit(this, copy,
            config, index, value, cursor, registries)))
            return false;
        if (!validate(copy, config, registries))
            return false;
        configure(copy, config);
        return true;
    }
}
