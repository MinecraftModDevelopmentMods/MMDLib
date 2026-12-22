package zone.moddev.mc.lib.gui.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.joml.Matrix4f;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.gui.layout.Rect;

class RecipeFluidRendererTest {
    @Test
    void clipsTheTranslatedRowInScreenCoordinates() {
        var pose = new Matrix4f().translation(130, 52, 400);
        assertEquals(new Rect(132, 74, 16, 16),
            RecipeFluidRenderer.screenBounds(pose, 2, 22, 16, 16));
        pose.scale(.75f);
        assertEquals(new Rect(131, 68, 13, 13),
            RecipeFluidRenderer.screenBounds(pose, 2, 22, 16, 16));
    }
}
