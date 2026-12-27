package zone.moddev.mc.lib.client.jei;

import java.text.NumberFormat;

import java.util.List;
import java.util.Locale;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IIngredientManager;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import net.neoforged.neoforge.fluids.FluidStack;

/** Ingredient presentation shared by standard and XML-positioned JEI slots. */
final class JeiRecipeSlots {
    private final IIngredientRenderer<ItemStack> ghostItems;
    private final IIngredientManager ingredients;

    JeiRecipeSlots(IIngredientManager ingredients) {
        this.ingredients = ingredients;
        ghostItems = JeiGhostRenderer
            .items(ingredients.getIngredientRenderer(VanillaTypes.ITEM_STACK));
    }

    private static boolean faded(RecipeIngredientRole role) {
        return role == RecipeIngredientRole.CATALYST
            || role == RecipeIngredientRole.RENDER_ONLY;
    }

    void items(IRecipeSlotBuilder slot, RecipeIngredientRole role,
        List<ItemStack> stacks) {
        slot.addItemStacks(stacks);
        if (faded(role))
            slot.setCustomRenderer(VanillaTypes.ITEM_STACK, ghostItems);
        else
            JeiRecipeCounts.fit(slot, stacks);
    }

    void fluids(IRecipeSlotBuilder slot, RecipeIngredientRole role,
        List<FluidStack> stacks) {
        if (stacks.isEmpty())
            return;
        int amount = stacks.getFirst().getAmount();
        long capacity = MachineRecipeLayout.fluidCapacity(amount);
        slot.addIngredients(NeoForgeTypes.FLUID_STACK, stacks);
        if (faded(role)) {
            slot.setCustomRenderer(NeoForgeTypes.FLUID_STACK,
                JeiGhostRenderer.fluids(ingredients.getIngredientRenderer(
                    NeoForgeTypes.FLUID_STACK), capacity));
            // JEI's ingredient-list renderer need not include the required
            // amount.
            slot.addRichTooltipCallback((view,
                tooltip) -> tooltip.add(Component.translatable(
                    "jei.mmdlib.machine.required_fluid", NumberFormat
                        .getIntegerInstance(Locale.ROOT).format(amount))));
        } else
            slot.setFluidRenderer(capacity, false, 16, 16);
    }
}
