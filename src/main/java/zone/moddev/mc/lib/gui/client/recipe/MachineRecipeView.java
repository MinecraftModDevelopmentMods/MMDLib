package zone.moddev.mc.lib.gui.client.recipe;

import java.math.BigInteger;

import java.text.NumberFormat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import net.neoforged.neoforge.fluids.FluidStack;

import zone.moddev.mc.lib.gui.client.RecipeFluidRenderer;
import zone.moddev.mc.lib.gui.client.recipe.RecipePresentation;
import zone.moddev.mc.lib.gui.layout.Rect;
import zone.moddev.mc.lib.machine.ingredient.MachineIngredient;
import zone.moddev.mc.lib.machine.recipe.MachineProduct;
import zone.moddev.mc.lib.machine.recipe.MachineRecipe;

/** The same ingredient positions and quantities for the drawer and JEI. */
public final class MachineRecipeView implements RecipePresentation {
    private final RecipeGrid grid;

    public record ItemCell(int x, int y, Role role, List<ItemStack> stacks,
        List<Component> notes) {
        public ItemCell {
            if (!stacks.isEmpty() && stacks.getFirst().getCount() > 1) {
                var lines = new ArrayList<Component>();
                lines.add(Component.translatable("jei.mmdlib.machine.quantity",
                    stacks.getFirst().getCount()));
                lines.addAll(notes);
                notes = List.copyOf(lines);
            }
        }
    }
    public record FluidCell(int x, int y, Role role, List<FluidStack> stacks,
        List<Component> notes) {
    }

    private final List<ItemCell> itemCells;
    private final List<FluidCell> fluidCells;
    private final int rows;
    private final Component duration;
    private final Component energy;
    private final LabelLayout labels;
    private final List<FormattedCharSequence> footer;

    public MachineRecipeView(MachineRecipe recipe, RecipeGrid grid) {
        this(recipe, grid, Component.empty());
    }

    public MachineRecipeView(MachineRecipe recipe, RecipeGrid grid,
        Component detail) {
        this(recipe, grid, detail, Set.of());
    }

    public MachineRecipeView(MachineRecipe recipe, RecipeGrid grid,
        Component detail, Set<String> ghostInputs) {
        this.grid = grid;
        var items = new ArrayList<ItemCell>();
        var fluids = new ArrayList<FluidCell>();
        int inputs = 0;
        var totalEnergy = new EnergyTotal();
        for (var group : recipe.inputs().entrySet())
            for (var part : group.getValue()) {
                if (part instanceof MachineIngredient.EnergyPart power) {
                    totalEnergy.add(power.amount());
                    continue;
                }
                int x = grid.x(false, inputs);
                int y = grid.y(false, inputs++);
                Role role = part instanceof MachineIngredient.ItemPart
                    && ghostInputs.contains(group.getKey())
                        ? Role.RENDER_ONLY
                        : part.consumed() ? Role.INPUT : Role.CATALYST;
                var notes = role == Role.INPUT
                    ? List.<Component>of()
                    : List.<Component>of(Component
                        .translatable("jei.mmdlib.machine.not_consumed"));
                switch (part) {
                    case MachineIngredient.ItemPart item -> items
                        .add(new ItemCell(x, y, role, item.items().hasNoItems()
                            ? List.of()
                            : Arrays.stream(item.items().getItems())
                                .map(stack -> stack.copyWithCount(item.count()))
                                .toList(),
                            notes));
                    case MachineIngredient.FluidPart fluid -> fluids.add(
                        new FluidCell(x, y, role, fluidInputs(fluid), notes));
                    case MachineIngredient.EnergyPart ignored ->
                        throw new IllegalStateException(
                            "Unexpected energy cell");
                }
            }
        int outputs = 0;
        for (var group : recipe.outputs().values())
            for (var product : group) {
                int x = grid.x(true, outputs);
                int y = grid.y(true, outputs++);
                var notes = product.chance() < 1
                    ? List.<Component>of(
                        Component.translatable("jei.mmdlib.machine.chance",
                            number(product.chance() * 100.0)))
                    : List.<Component>of();
                switch (product) {
                    case MachineProduct.ItemProduct item ->
                        items.add(new ItemCell(x, y, Role.OUTPUT,
                            List.of(item.stack()), notes));
                    case MachineProduct.FluidProduct productFluid -> {
                        var amount = productFluid.fluid();
                        fluids
                            .add(new FluidCell(x, y, Role.OUTPUT,
                                List.of(new FluidStack(amount.fluid(),
                                    amount.amount(), amount.components())),
                                notes));
                    }
                }
            }
        rows = Math.max(1, Math.max(Math.ceilDiv(inputs, grid.inputColumns()),
            Math.ceilDiv(outputs, grid.outputColumns())));
        itemCells = List.copyOf(items);
        fluidCells = List.copyOf(fluids);
        duration = Component.translatable("jei.mmdlib.machine.time",
            number(recipe.time() / 20.0));
        energy = totalEnergy.empty()
            ? Component.empty()
            : Component.translatable("jei.mmdlib.machine.energy",
                totalEnergy.formatted());
        var font = Minecraft.getInstance().font;
        labels = LabelLayout.fit(grid, font.width(duration),
            font.width(energy));
        var lines = new ArrayList<FormattedCharSequence>();
        int width = grid.width() - 4;
        if (labels.stacked()) {
            lines.addAll(font.split(duration, width));
            if (!totalEnergy.empty())
                lines.addAll(font.split(energy, width));
        }
        if (!detail.getString().isEmpty())
            lines.addAll(font.split(detail, width));
        footer = List.copyOf(lines);
    }

    // Slot origins are preferred anchors, but the labels can use the full row.
    record LabelLayout(int durationX, int energyX, boolean stacked) {
        static LabelLayout fit(RecipeGrid grid, int duration, int energy) {
            int gap = energy == 0 ? 0 : 4;
            int lastEnergyX = grid.width() - 2 - energy;
            int lastDurationX = lastEnergyX - gap - duration;
            if (lastDurationX < 2)
                return new LabelLayout(2, 2, true);
            int timeX = Math.clamp(grid.inputX(), 2, lastDurationX);
            return new LabelLayout(timeX,
                Math.clamp(grid.outputX(), timeX + duration + gap, lastEnergyX),
                false);
        }
    }

    /**
     * Prefer sources for mixed tags, retaining explicit flowing-only inputs.
     */
    public static List<FluidStack> fluidInputs(
        MachineIngredient.FluidPart part) {
        var sources = part.fluids().stream().filter(holder -> holder.value()
            .isSource(holder.value().defaultFluidState())).toList();
        return (sources.isEmpty() ? part.fluids().stream() : sources.stream())
            .map(holder -> new FluidStack(holder, part.millibuckets()))
            .toList();
    }

    public List<ItemCell> itemCells() {
        return itemCells;
    }
    public List<FluidCell> fluidCells() {
        return fluidCells;
    }
    @Override
    public List<Fluid> fluids() {
        return fluidCells.stream().flatMap(cell -> cell.stacks().stream()
            .map(stack -> new Fluid(stack, cell.role()))).toList();
    }
    public boolean available() {
        return itemCells.stream().noneMatch(cell -> cell.stacks().isEmpty())
            && fluidCells.stream().noneMatch(cell -> cell.stacks().isEmpty());
    }
    @Override
    public int width() {
        return grid.width();
    }
    @Override
    public int height() {
        return footerY() + footer.size() * 10 + 1;
    }

    private int footerY() {
        return rows * grid.pitch() + grid.top() + (labels.stacked() ? 0 : 10);
    }

    @Override
    public List<Item> items() {
        return itemCells.stream().filter(cell -> !cell.stacks().isEmpty())
            .map(cell -> new Item(cell.x(), cell.y(), current(cell.stacks()),
                cell.role(), cell.notes()))
            .toList();
    }

    @Override
    public List<Tooltip> tooltips() {
        return fluidCells.stream().filter(cell -> !cell.stacks().isEmpty())
            .map(cell -> {
                var fluid = current(cell.stacks());
                var lines = new ArrayList<Component>();
                lines.add(Component.translatable("screen.mmdlib.tank.contents",
                    fluid.getAmount(), fluid.getHoverName()));
                lines.addAll(cell.notes());
                return new Tooltip(new Rect(cell.x(), cell.y(), 16, 16), lines);
            }).toList();
    }

    @Override
    public void drawBackground(GuiGraphics graphics) {
        drawFrame(graphics);
        for (var cell : fluidCells) {
            if (cell.stacks().isEmpty())
                continue;
            var fluid = current(cell.stacks());
            RecipeFluidRenderer.draw(graphics, cell.x(), cell.y(), 16, 16,
                fluid, 1);
            RecipeAmounts.fluid(graphics, cell.x(), cell.y(),
                fluid.getAmount());
        }
    }

    public void drawFrame(GuiGraphics graphics) {
        itemCells.forEach(cell -> graphics.blitSprite(grid.itemSlot(),
            cell.x() - 1, cell.y() - 1, 18, 18));
        fluidCells.forEach(cell -> graphics.blitSprite(grid.fluidSlot(),
            cell.x() - 1, cell.y() - 1, 18, 18));
        graphics.blitSprite(grid.arrow(), grid.arrowX(), grid.arrowY(),
            grid.arrowWidth(), grid.arrowHeight());
        var font = Minecraft.getInstance().font;
        if (!labels.stacked()) {
            graphics.drawString(font, duration, labels.durationX(),
                footerY() - 10, 0xff333333, false);
            graphics.drawString(font, energy, labels.energyX(), footerY() - 10,
                0xff333333, false);
        }
        for (int i = 0; i < footer.size(); i++)
            graphics.drawString(font, footer.get(i), 2, footerY() + i * 10,
                0xff333333, false);
    }

    private static <T> T current(List<T> stacks) {
        var level = Minecraft.getInstance().level;
        return stacks.get(level == null
            ? 0
            : Math.floorMod(level.getGameTime() / 20, stacks.size()));
    }

    // Each group can require a full long. Keep their combined cost exact.
    static final class EnergyTotal {
        private BigInteger total = BigInteger.ZERO;

        void add(long amount) {
            total = total.add(BigInteger.valueOf(amount));
        }

        boolean empty() {
            return total.signum() == 0;
        }

        String formatted() {
            return NumberFormat.getIntegerInstance(Locale.ROOT).format(total);
        }
    }

    private static String number(double amount) {
        var format = NumberFormat.getNumberInstance(Locale.ROOT);
        format.setMaximumFractionDigits(2);
        return format.format(amount);
    }
}
