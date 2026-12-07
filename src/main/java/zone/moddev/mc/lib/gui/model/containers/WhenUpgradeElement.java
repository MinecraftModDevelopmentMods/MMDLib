package zone.moddev.mc.lib.gui.model.containers;

import java.util.List;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

import zone.moddev.mc.lib.gui.layout.LayoutContext;
import zone.moddev.mc.lib.gui.layout.TextMeasure;
import zone.moddev.mc.lib.gui.model.Align;
import zone.moddev.mc.lib.gui.model.Common;
import zone.moddev.mc.lib.gui.model.Element;
import zone.moddev.mc.lib.gui.model.containers.BoxElement;
import zone.moddev.mc.lib.gui.model.containers.SelectiveContainer;
import zone.moddev.mc.lib.gui.sync.ElementStateView;
import zone.moddev.mc.lib.gui.sync.ElementSync;
import zone.moddev.mc.lib.gui.sync.SynchronizedElement;
import zone.moddev.mc.lib.machine.feature.ProcessorMachine;

public final class WhenUpgradeElement extends BoxElement
    implements SynchronizedElement, SelectiveContainer {

    public static final ElementSync<Boolean> INSTALLED = ElementSync
        .field(ResourceLocation.parse("mmdlib:upgrade_installed"),
            ByteBufCodecs.BOOL.cast(), 1, e -> false)
        .sample(source -> source.machine() instanceof ProcessorMachine machine
            && ((WhenUpgradeElement) source.element()).installed(machine))
        .affectsLayout().build();
    private final String inventory;
    private final TagKey<Item> tag;
    public WhenUpgradeElement(Common common, String inventory,
        ResourceLocation tag, List<Element> children) {
        super(common, true, 0, 2, Align.CENTER, children);
        this.inventory = inventory;
        this.tag = TagKey.create(Registries.ITEM, tag);
    }
    private boolean installed(ProcessorMachine machine) {
        return machine.inventoryContents(inventory).stream()
            .anyMatch(stack -> !stack.isEmpty() && stack.is(tag));
    }
    public List<ElementSync<?>> synchronizedValues() {
        return List.of(INSTALLED);
    }
    public boolean childVisible(Element child, ElementStateView state) {
        return state.get(this, INSTALLED);
    }
    public boolean collapsed(TextMeasure text) {
        return !(text instanceof LayoutContext layout
            && layout.state().get(this, INSTALLED));
    }
    @Override
    public int[] measure(TextMeasure text) {
        return collapsed(text) ? new int[]{0, 0} : super.measure(text);
    }
}
