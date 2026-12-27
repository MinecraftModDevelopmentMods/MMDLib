package zone.moddev.mc.lib.gui.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.gui.layout.Rect;
import zone.moddev.mc.lib.gui.model.Common;
import zone.moddev.mc.lib.gui.model.SlotKind;
import zone.moddev.mc.lib.gui.model.SlotSize;
import zone.moddev.mc.lib.gui.model.elements.ItemSlotElement;
import zone.moddev.mc.lib.gui.model.elements.SlotElement;

class ConditionalItemSlotRendererTest {
    @Test
    void hintsFollowNativeItemSizeAndPosition() {
        var frame = new Rect(10, 30, 34, 34);
        for (int size : new int[]{4, 12, 15, 16, 24, 32}) {
            var appearance = new SlotElement.Appearance(SlotSize.NORMAL,
                Optional.empty(), Optional.empty(),
                ResourceLocation.parse("mmdlib:slot"), .42f, Optional.empty(),
                size);
            var slot = new ItemSlotElement(Common.empty(), 0, SlotKind.NORMAL,
                appearance);
            int inset = (34 - size) / 2;
            assertEquals(new Rect(10 + inset, 30 + inset, size, size),
                ConditionalItemSlotRenderer.hintBounds(slot, frame));
        }
    }
}
