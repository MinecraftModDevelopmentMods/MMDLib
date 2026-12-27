package zone.moddev.mc.lib.gui.client;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

import zone.moddev.mc.lib.api.automation.FilterControl;

final class FilterSamplesBehavior implements ElementBehavior {
    private static final SlotRenderer RENDERER = new SlotRenderer();
    private final FilterControl.Samples element;
    private final ElementAccess access;

    FilterSamplesBehavior(FilterControl.Samples element, ElementAccess access) {
        this.element = element;
        this.access = access;
    }

    private int index(double x, double y) {
        return element.sampleIndex(access.bounds(), x, y);
    }

    public Click mouseClicked(double x, double y, int button) {
        int index = index(x, y);
        if (index < 0 || button < 0 || button > 1)
            return Click.PASS;
        FilterEdits.submit(access, element, index,
            button == 1 ? "clear" : "sample");
        return Click.CAPTURE;
    }

    public List<Component> tooltip(int x, int y) {
        int index = index(x, y);
        if (index < 0)
            return List.of();
        return element
            .sampleTooltip(FilterDrawing.configuration(access.value()), index);
    }

    static void render(FilterControl.Samples element,
        ElementRenderers.Context c) {
        var r = c.bounds();
        var data = FilterDrawing.configuration(c.value());
        for (int i = 0; i < element.count(); i++) {
            var bounds = element.sampleBounds(r, i);
            var slot = element.sampleSlot(i);
            var item = element.sampleDisplay(data, i);
            var fluid = item.isEmpty()
                ? element.sampleFluid(data, i)
                : FluidStack.EMPTY;
            if (!fluid.isEmpty() && IClientFluidTypeExtensions
                .of(fluid.getFluid()).getStillTexture(fluid) == null)
                item = new ItemStack(Items.GLASS_BOTTLE);
            RENDERER.draw(c.graphics(), bounds, slot, item, ItemStack.EMPTY,
                c.access().groupColour(element));
            if (!item.isEmpty() || fluid.isEmpty())
                continue;
            var pos = slot.itemPosition(bounds);
            int size = slot.appearance().itemSize();
            RecipeFluidRenderer.draw(c.graphics(), pos[0], pos[1], size, size,
                fluid, 1);
        }
    }
}
