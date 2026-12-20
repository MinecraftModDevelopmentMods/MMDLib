package zone.moddev.mc.lib.gui.client.recipe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/** Quantity labels share the bottom-right corner of a 16-pixel recipe cell. */
public final class RecipeAmounts {
    private RecipeAmounts() {
    }

    static float scale(int width) {
        return width <= 16 ? 1f : 16f / width;
    }

    static void decorate(GuiGraphics graphics, ItemStack stack, int x, int y) {
        decorate(graphics, Minecraft.getInstance().font, stack, x, y);
    }

    /** Whether a viewer needs to replace the standard item count label. */
    public static boolean oversized(Font font, ItemStack stack) {
        return stack.getCount() > 1
            && font.width(Integer.toString(stack.getCount())) > 16;
    }

    /** Draw normal item decorations and fit the count to one recipe slot. */
    public static void decorate(GuiGraphics graphics, Font font,
        ItemStack stack, int x, int y) {
        String text = Integer.toString(stack.getCount());
        int width = font.width(text);
        if (stack.getCount() == 1 || width <= 16) {
            graphics.renderItemDecorations(font, stack, x, y);
            return;
        }
        // Suppress only the vanilla count, keeping bars and item decorators.
        graphics.renderItemDecorations(font, stack, x, y, "");
        draw(graphics, font, x, y, text, width, 200);
    }

    static void fluid(GuiGraphics graphics, int x, int y, int amount) {
        String text = Integer.toString(amount);
        var font = Minecraft.getInstance().font;
        draw(graphics, font, x, y, text, font.width(text), 0);
    }

    private static void draw(GuiGraphics graphics, Font font, int x, int y,
        String text, int width, int depth) {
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
