package zone.moddev.mc.lib.gui.client.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class RecipeGridTest {
    private RecipeGrid parse(String xml) throws Exception {
        return RecipeGrid.parse(
            new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void customColumnsAndSprites() throws Exception {
        assertEquals(RecipeGrid.DEFAULT, parse("<recipe-grid/>"));
        var grid = parse(
            "<recipe-grid input-columns='2' top='5' fluid-slot='demo:tank' arrow='demo:heat'/>");
        assertEquals(2, grid.x(false, 2));
        assertEquals(25, grid.y(false, 2));
        assertEquals(5, grid.y(true, 2));
        assertEquals("demo:tank", grid.fluidSlot().toString());
        assertEquals("demo:heat", grid.arrow().toString());
        assertEquals(RecipeGrid.DEFAULT.itemSlot(), grid.itemSlot());
    }

    @Test
    void recipeLabelsShiftOrStackBeforeReachingTheGridEdge() throws Exception {
        var grid = parse(
            "<recipe-grid width='260' output-x='240' output-columns='1'/>");
        assertEquals(new MachineRecipeView.LabelLayout(2, 198, false),
            MachineRecipeView.LabelLayout.fit(grid, 80, 60));
        assertEquals(new MachineRecipeView.LabelLayout(2, 76, false),
            MachineRecipeView.LabelLayout.fit(RecipeGrid.DEFAULT, 40, 50));
        assertEquals(new MachineRecipeView.LabelLayout(2, 103, false),
            MachineRecipeView.LabelLayout.fit(RecipeGrid.DEFAULT, 97, 50));
        assertEquals(new MachineRecipeView.LabelLayout(2, 2, true),
            MachineRecipeView.LabelLayout.fit(RecipeGrid.DEFAULT, 98, 50));
        assertEquals(new MachineRecipeView.LabelLayout(2, 2, true),
            MachineRecipeView.LabelLayout.fit(RecipeGrid.DEFAULT, 152, 0));
    }

    @Test
    void itemAndFluidAmountsFitTheFirstSlotWithoutEnlargingShortLabels() {
        assertEquals(1f, RecipeAmounts.scale(12));
        assertEquals(1f, RecipeAmounts.scale(16));
        int right = RecipeGrid.DEFAULT.x(false, 0) + 16;
        for (int width : new int[]{17, 18, 24, 60})
            assertEquals(RecipeGrid.DEFAULT.x(false, 0),
                right - width * RecipeAmounts.scale(width), 0.001f);
    }

    @Test
    void energyCostsKeepEveryDigitAcrossGroups() {
        var single = new MachineRecipeView.EnergyTotal();
        single.add(9_007_199_254_740_993L);
        assertEquals("9,007,199,254,740,993", single.formatted());

        var combined = new MachineRecipeView.EnergyTotal();
        combined.add(5_000_000_000_000_000_000L);
        combined.add(5_000_000_000_000_000_000L);
        assertEquals("10,000,000,000,000,000,000", combined.formatted());
    }

    @Test
    void invalidGeometryAndExternalMarkupAreRejected() {
        assertThrows(IllegalArgumentException.class,
            () -> parse("<recipe-grid pitch='0'/>"));
        assertThrows(IllegalArgumentException.class,
            () -> parse("<recipe-grid width='32'/>"));
        assertThrows(org.xml.sax.SAXException.class,
            () -> parse("<!DOCTYPE recipe-grid><recipe-grid/>"));
    }
}
