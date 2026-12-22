package zone.moddev.mc.lib.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.gui.layout.Rect;

class RectVisibilityTest {
    @Test
    void overlayMasksExactlyTheCoveredPixels() {
        var target = new Rect(-4, 8, 10, 6);
        for (var cover : java.util.List.of(target, new Rect(-2, 9, 4, 3),
            new Rect(0, 7, 9, 5), new Rect(6, 8, 2, 6),
            new Rect(-6, 7, 20, 20))) {
            var visible = target.subtract(cover);
            for (int x = -8; x < 16; x++)
                for (int y = 5; y < 30; y++) {
                    int hits = 0;
                    for (var region : visible)
                        if (region.contains(x, y))
                            hits++;
                    assertEquals(
                        target.contains(x, y) && !cover.contains(x, y) ? 1 : 0,
                        hits);
                }
        }
    }
}
