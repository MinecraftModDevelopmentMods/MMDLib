package zone.moddev.mc.lib.gui.model.containers;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.gui.layout.ElementLayouts;
import zone.moddev.mc.lib.gui.model.Align;
import zone.moddev.mc.lib.gui.model.Common;
class WhenUpgradeElementTest {
    @Test
    void hiddenSectionDoesNotAddSpacing() {
        var box = new BoxElement(Common.empty(), true, 3, 0, Align.CENTER,
            List.of());
        var hidden = new WhenUpgradeElement(Common.empty(), "upgrades",
            ResourceLocation.parse("test:speed"), List.of(box));
        assertEquals(14,
            ElementLayouts.stack(List.of(box, hidden, box), 2, t -> 0)[1]);
    }
}
