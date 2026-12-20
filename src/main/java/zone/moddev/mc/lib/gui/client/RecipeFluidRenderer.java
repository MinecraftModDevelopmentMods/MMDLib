package zone.moddev.mc.lib.gui.client;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.material.Fluid;

import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

import org.joml.Matrix4fc;
import org.joml.Vector3f;

import org.lwjgl.opengl.GL11;

import zone.moddev.mc.lib.gui.layout.Rect;

public final class RecipeFluidRenderer {
    private RecipeFluidRenderer() {
    }

    public static void draw(GuiGraphics graphics, int x, int y, int width,
        int height, Fluid fluid, float opacity) {
        var extensions = IClientFluidTypeExtensions.of(fluid);
        draw(graphics, x, y, width, height, extensions.getStillTexture(),
            extensions.getTintColor(), opacity);
    }

    public static void draw(GuiGraphics graphics, int x, int y, int width,
        int height, FluidStack stack, float opacity) {
        if (height <= 0 || stack.isEmpty())
            return;
        var extensions = IClientFluidTypeExtensions.of(stack.getFluid());
        draw(graphics, x, y, width, height, extensions.getStillTexture(stack),
            extensions.getTintColor(stack), opacity);
    }

    // GUI scissors use screen coordinates even when a drawer translates its
    // rows.
    static Rect screenBounds(Matrix4fc pose, int x, int y, int width,
        int height) {
        var min = new Vector3f();
        var max = new Vector3f();
        pose.transformAab(x, y, 0, x + width, y + height, 0, min, max);
        int left = (int) Math.floor(min.x);
        int top = (int) Math.floor(min.y);
        return new Rect(left, top, (int) Math.ceil(max.x) - left,
            (int) Math.ceil(max.y) - top);
    }

    private static void draw(GuiGraphics graphics, int x, int y, int width,
        int height, net.minecraft.resources.ResourceLocation texture, int tint,
        float opacity) {
        if (width <= 0 || height <= 0 || opacity <= 0 || texture == null)
            return;
        graphics.flush();
        boolean blending = GL11.glIsEnabled(GL11.GL_BLEND);
        float[] previous = RenderSystem.getShaderColor().clone();
        var sprite = Minecraft.getInstance()
            .getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture);
        try {
            graphics.setColor(((tint >>> 16) & 255) / 255f,
                ((tint >>> 8) & 255) / 255f, (tint & 255) / 255f,
                Math.min(1, opacity) * (tint >>> 24) / 255f);
            RenderSystem.enableBlend();
            var clip = screenBounds(graphics.pose().last().pose(), x, y, width,
                height);
            graphics.enableScissor(clip.x(), clip.y(), clip.right(),
                clip.bottom());
            try {
                for (int dy = 0; dy < height; dy += 16)
                    for (int dx = 0; dx < width; dx += 16)
                        graphics.blit(x + dx, y + dy, 0, 16, 16, sprite);
                graphics.flush();
            } finally {
                graphics.disableScissor();
            }
        } finally {
            graphics.setColor(previous[0], previous[1], previous[2],
                previous[3]);
            if (!blending)
                RenderSystem.disableBlend();
        }
    }
}
