package zone.moddev.mc.lib.client.jei;

import java.util.List;
import java.util.function.Function;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import zone.moddev.mc.lib.gui.client.recipe.MachineRecipeView;

/**
 * Keep all alternative stacks searchable while using the drawer's cell
 * positions and sprites.
 */
public final class GridRecipeCategory<T> extends AbstractRecipeCategory<T> {
    private final Function<T, MachineRecipeView> view;
    private final Function<T, ResourceLocation> id;

    public GridRecipeCategory(RecipeType<T> type, Component title,
        IDrawable icon, List<T> entries, Function<T, MachineRecipeView> view,
        Function<T, ResourceLocation> id) {
        super(type, title, icon,
            entries.stream().map(view).mapToInt(MachineRecipeView::width).max()
                .orElse(1),
            entries.stream().map(view).mapToInt(MachineRecipeView::height).max()
                .orElse(1));
        this.view = view;
        this.id = id;
    }

    @Override
    public boolean isHandled(T entry) {
        return view.apply(entry).available();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, T entry,
        IFocusGroup focuses) {
        var recipe = view.apply(entry);
        // A tag reload may invalidate a view after JEI indexed the recipe.
        if (!recipe.available())
            return;
        for (var cell : recipe.itemCells()) {
            var slot = builder
                .addSlot(RecipeIngredientRole.valueOf(cell.role().name()),
                    cell.x(), cell.y())
                .addItemStacks(cell.stacks()).addRichTooltipCallback(
                    (view, tooltip) -> cell.notes().forEach(tooltip::add));
            JeiRecipeCounts.fit(slot, cell.stacks());
        }
        for (var cell : recipe.fluidCells())
            builder
                .addSlot(RecipeIngredientRole.valueOf(cell.role().name()),
                    cell.x(), cell.y())
                .setFluidRenderer(cell.stacks().getFirst().getAmount(), false,
                    16, 16)
                .addIngredients(NeoForgeTypes.FLUID_STACK, cell.stacks())
                .addRichTooltipCallback(
                    (slot, tooltip) -> cell.notes().forEach(tooltip::add));
    }

    @Override
    public void draw(T entry, IRecipeSlotsView slots, GuiGraphics graphics,
        double mouseX, double mouseY) {
        var recipe = view.apply(entry);
        if (recipe.available())
            recipe.drawFrame(graphics);
    }

    @Override
    public ResourceLocation getRegistryName(T entry) {
        return id.apply(entry);
    }

}
