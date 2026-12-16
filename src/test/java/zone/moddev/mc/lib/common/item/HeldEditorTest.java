package zone.moddev.mc.lib.common.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.ResourceType;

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
    void javaLayoutCompilesWithoutAnXmlDefinitionBeforeOpening() {
        var layout = layout(56);
        assertEquals(128, layout.actions().size());
        assertEquals(new BasicFilterMenu.Action("colour", 15, ""),
            layout.actions().getLast());
        assertThrows(IllegalArgumentException.class, () -> layout(57));
    }
}
