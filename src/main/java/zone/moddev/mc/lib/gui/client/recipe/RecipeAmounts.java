package zone.moddev.mc.lib.gui.client.recipe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/** Quantity labels share the bottom-right corner of a 16-pixel recipe cell. */
final class RecipeAmounts {
    private RecipeAmounts() {
    }

    static float scale(int width) {
        return width <= 16 ? 1f : 16f / width;
    }

    static void decorate(GuiGraphics graphics, ItemStack stack, int x, int y) {
        var font = Minecraft.getInstance().font;
        String text = Integer.toString(stack.getCount());
        int width = font.width(text);
        if (width <= 16) {
            graphics.renderItemDecorations(font, stack, x, y);
            return;
        }
        // Suppress only the vanilla count, keeping bars and item decorators.
        graphics.renderItemDecorations(font, stack, x, y, "");
        draw(graphics, x, y, text, width, 200);
    }

    static void fluid(GuiGraphics graphics, int x, int y, int amount) {
        String text = Integer.toString(amount);
        draw(graphics, x, y, text, Minecraft.getInstance().font.width(text), 0);
    }

    private static void draw(GuiGraphics graphics, int x, int y, String text,
        int width, int depth) {
        var font = Minecraft.getInstance().font;
        float scale = scale(width);
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(x + 16, y + 16, depth);
            pose.scale(scale, scale, 1);
            graphics.drawString(font, text, -width, -font.lineHeight,
                0xffffffff, true);
        } finally {
            pose.popPose();
        }
    }
}
