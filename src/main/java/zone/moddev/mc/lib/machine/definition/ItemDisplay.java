package zone.moddev.mc.lib.machine.definition;

import java.util.Map;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.gui.model.ProcessorVariable;
import zone.moddev.mc.lib.machine.feature.Processor;

/**
 * One model driven by either a visual variable or a real storage slot.
 * Coordinates are in blocks.
 */
public record ItemDisplay(ProcessorVariable variable, double x, double y,
    float width, float height, int slot, Mode mode, double z, boolean emissive,
    double bob, int bobTicks, int spinTicks) {
    public enum Mode {
        OVERLAY, PEDESTAL
    }

    public ItemDisplay(ProcessorVariable variable, double x, double y,
        float width, float height) {
        this(variable, x, y, width, height, -1, Mode.OVERLAY, .5, false, 0, 80,
            0);
    }

    public ItemDisplay {
        if ((variable == null) == (slot < 0) || slot < -1)
            throw new IllegalArgumentException(
                "Expected exactly one item display source (variable or slot)");
        if (mode == null || !Double.isFinite(z) || z < 0 || z > 1
            || !Double.isFinite(bob) || bob < 0 || bob > .5 || bobTicks < 1
            || spinTicks < 0
            || mode == Mode.OVERLAY && (bob != 0 || spinTicks != 0 || z != .5))
            throw new IllegalArgumentException(
                "Invalid item display depth or animation (pedestal only)");
        if (!Double.isFinite(x) || !Double.isFinite(y) || x < 0 || x > 1
            || y < 0 || y > (mode == Mode.PEDESTAL ? 2 : 1)
            || !Float.isFinite(width) || !Float.isFinite(height) || width <= 0
            || width > 1 || height <= 0 || height > 1)
            throw new IllegalArgumentException(
                "Invalid item display position or dimensions");
    }

    public void validate(Map<String, Processor<?>> processors) {
        if (variable == null)
            return;
        var value = variable.defaultValue(processors);
        if (!(value instanceof ItemStack) && !(value instanceof String))
            throw new IllegalArgumentException(
                "Item display requires a synchronized ItemStack or item-ID string variable");
        if (value instanceof String id && !id.isEmpty()
            && ResourceLocation.tryParse(id) == null)
            throw new IllegalArgumentException(
                "Invalid default item display ID: " + id);
    }

    /**
     * A front overlay follows the face. A pedestal stays upright even on
     * vertical machines.
     */
    public net.minecraft.world.phys.Vec3 offset(
        net.minecraft.core.Direction facing) {
        if (mode == Mode.PEDESTAL)
            return MachineFacing.point(facing.getAxis().isVertical()
                ? net.minecraft.core.Direction.NORTH
                : facing, 1 - x, y, z);
        return MachineFacing.point(facing, 1 - x, y, -.002);
    }
}
