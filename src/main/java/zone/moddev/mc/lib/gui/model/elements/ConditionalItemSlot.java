package zone.moddev.mc.lib.gui.model.elements;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.gui.model.Common;
import zone.moddev.mc.lib.gui.model.SlotKind;
import zone.moddev.mc.lib.gui.model.elements.ItemSlotElement;
import zone.moddev.mc.lib.gui.runtime.ScreenHost;
import zone.moddev.mc.lib.gui.sync.ElementStateView;
import zone.moddev.mc.lib.gui.sync.ElementSync;
import zone.moddev.mc.lib.gui.sync.SynchronizedElement;

/**
 * A synchronized slot hint. Enforce admission in the backing inventory so
 * automation and menus agree. Disabled contents remain visible and removable.
 */
public abstract class ConditionalItemSlot extends ItemSlotElement
    implements SynchronizedElement {
    private static final ElementSync<Boolean> ENABLED = ElementSync
        .field(ResourceLocation.parse("mmdlib:slot_enabled"),
            ByteBufCodecs.BOOL.cast(), 1,
            element -> ((ConditionalItemSlot) element).initiallyEnabled)
        .sample(source -> ((ConditionalItemSlot) source.element())
            .enabledOn(source.machine()))
        .build();
    private final boolean initiallyEnabled;
    private final Component disabledReason;

    protected ConditionalItemSlot(Common common, int index, SlotKind kind,
        Appearance appearance, boolean initiallyEnabled,
        Component disabledReason) {
        super(common, index, kind, appearance);
        this.initiallyEnabled = initiallyEnabled;
        this.disabledReason = disabledReason;
    }

    protected abstract boolean enabledOn(Object host);
    public abstract ItemStack sample();

    @Override
    public List<ElementSync<?>> synchronizedValues() {
        return List.of(ENABLED);
    }
    public boolean enabled(ElementStateView state) {
        return state.get(this, ENABLED);
    }

    @Override
    public List<Component> tooltip(ScreenHost host, ItemStack carried) {
        return enabledOn(host)
            ? super.tooltip(host, carried)
            : List.of(disabledReason);
    }
}
