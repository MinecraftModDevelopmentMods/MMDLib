package zone.moddev.mc.lib.common.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.gui.layout.ElementFragmentLayout;
import zone.moddev.mc.lib.gui.model.Common;
import zone.moddev.mc.lib.gui.model.Text;
import zone.moddev.mc.lib.gui.model.elements.LabelElement;

class HeldEditorTest {
    private static BasicFilterMenu.Layout layout(int count) {
        return BasicFilterMenu.Layout.create(
            ResourceLocation.parse("example:java_only"),
            new FilterControl.Box("row", false,
                java.util.List.of(
                    new FilterControl.Samples("samples", count,
                        ResourceType.ITEMS),
                    new FilterControl.DyePalette("colour"))));
    }

    @Test
    void translatedLabelWrappingLeavesTheLastPaletteRowReachable() {
        var label = new LabelElement(Common.empty(),
            new Text("example.label", java.util.Optional.empty()));
        var palette = new FilterControl.DyePalette("colour");
        var controls = new FilterControl.Box("row", true,
            java.util.List.of(label, palette));
        var menu = BasicFilterMenu.Layout
            .create(ResourceLocation.parse("example:translated"), controls);
        var measured = ElementFragmentLayout.of(controls, BasicFilterMenu.WIDTH,
            text -> 90);
        assertEquals(36, menu.panel().height());
        assertEquals(47, measured.height());
        var bottom = BasicFilterMenu.Viewport.fit(measured.height(), 169,
            Integer.MAX_VALUE);
        assertEquals(11, bottom.scroll());
        assertEquals(bottom.height(),
            measured.bounds().get(palette).bottom() - bottom.scroll());
    }

    @Test
    void largeEditorScrollsWithoutMovingTheInventory() {
        int content = layout(56).panel().height();
        var top = BasicFilterMenu.Viewport.fit(content, 240, -18);
        var bottom = BasicFilterMenu.Viewport.fit(content, 240,
            Integer.MAX_VALUE);
        assertEquals(232, top.imageHeight());
        assertEquals(0, top.scroll());
        assertEquals(top.height(), bottom.height());
        assertEquals(content, bottom.height() + bottom.scroll());
        var resized = BasicFilterMenu.Viewport.fit(content, 480,
            bottom.scroll());
        assertEquals(0, resized.scroll());
        assertEquals(content, resized.height());
    }

    @Test
    void javaLayoutCompilesWithoutAnXmlDefinitionBeforeOpening() {
        var layout = layout(56);
        assertEquals(128, layout.actions().size());
        assertEquals(new BasicFilterMenu.Action("colour", 15, ""),
            layout.actions().getLast());
        assertThrows(IllegalArgumentException.class, () -> layout(57));
    }
}
