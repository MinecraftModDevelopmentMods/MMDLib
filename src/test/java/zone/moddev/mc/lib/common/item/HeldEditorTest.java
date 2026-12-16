package zone.moddev.mc.lib.common.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.automation.ConfigurableAddon;
import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.ResourceType;

class HeldEditorTest {
    private static ConfigurableAddon editor(int count) {
        return new ConfigurableAddon() {
            public ResourceLocation editorType(ItemStack stack) {
                return ResourceLocation.parse("example:java_only");
            }
            public FilterControl controls(ItemStack stack) {
                return new FilterControl.Box("row", false,
                    java.util.List.of(
                        new FilterControl.Samples("samples", count,
                            ResourceType.ITEMS),
                        new FilterControl.DyePalette("colour")));
            }
        };
    }

    @Test
    void javaProviderCompilesWithoutAnXmlDefinitionBeforeOpening() {
        var layout = BasicFilterMenu.Layout.create(editor(56), ItemStack.EMPTY);
        assertEquals(128, layout.actions().size());
        assertEquals(new BasicFilterMenu.Action("colour", 15, ""),
            layout.actions().getLast());
        assertThrows(IllegalArgumentException.class,
            () -> BasicFilterMenu.Layout.create(editor(57), ItemStack.EMPTY));
    }
}
