package zone.moddev.mc.lib.client.jei;

import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.ingredients.IIngredientRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import org.jetbrains.annotations.Nullable;

import zone.moddev.mc.lib.gui.client.recipe.RecipeAmounts;

/**
 * Leave JEI's native renderer in place unless a count would spill into another
 * slot.
 */
enum JeiRecipeCounts implements IIngredientRenderer<ItemStack> {
    INSTANCE;

    static void fit(IRecipeSlotBuilder slot, List<ItemStack> stacks) {
        var client = Minecraft.getInstance();
        for (var stack : stacks) {
            if (stack.getCount() > 1 && RecipeAmounts
                .oversized(INSTANCE.getFontRenderer(client, stack), stack)) {
                slot.setCustomRenderer(VanillaTypes.ITEM_STACK, INSTANCE);
                return;
            }
        }
    }

    @Override
    public Font getFontRenderer(Minecraft client, ItemStack stack) {
        var font = IClientItemExtensions.of(stack).getFont(stack,
            IClientItemExtensions.FontContext.TOOLTIP);
        return font == null ? client.font : font;
    }

    @Override
    public void render(GuiGraphics graphics, ItemStack stack) {
        RenderSystem.enableDepthTest();
        graphics.renderFakeItem(stack, 0, 0);
        RecipeAmounts.decorate(graphics,
            getFontRenderer(Minecraft.getInstance(), stack), stack, 0, 0);
        RenderSystem.disableBlend();
    }

    @Override
    @SuppressWarnings("removal")
    public List<Component> getTooltip(ItemStack stack, TooltipFlag flag) {
        var client = Minecraft.getInstance();
        return getTooltip(stack, Item.TooltipContext.of(client.level),
            client.player, flag);
    }

    @Override
    public List<Component> getTooltip(ItemStack stack,
        Item.TooltipContext context, @Nullable Player player,
        TooltipFlag flag) {
        return stack.getTooltipLines(context, player, flag);
    }
}
