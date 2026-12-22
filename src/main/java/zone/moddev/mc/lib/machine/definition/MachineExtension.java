package zone.moddev.mc.lib.machine.definition;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

import zone.moddev.mc.lib.machine.presentation.VisualCondition;

/** An owned secondary block. Its controller holds all persistent state. */
public record MachineExtension(String id, ResourceLocation block,
    BlockPos offset, boolean rotate, boolean collision, boolean interaction,
    boolean breakController, boolean pickController,
    boolean requiredForPlacement, boolean requiredForProcessing,
    boolean autoRepair, float hardness, String sound,
    MachineAppearance appearance, String when, String atomicGroup) {
    public MachineExtension(String id, ResourceLocation block, BlockPos offset,
        boolean rotate, boolean collision, boolean interaction,
        boolean breakController, boolean pickController,
        boolean requiredForPlacement, boolean requiredForProcessing,
        boolean autoRepair, float hardness, String sound,
        MachineAppearance appearance) {
        this(id, block, offset, rotate, collision, interaction, breakController,
            pickController, requiredForPlacement, requiredForProcessing,
            autoRepair, hardness, sound, appearance, null, null);
    }

    /**
     * Activation may depend on machine inputs, never the footprint it controls.
     */
    public VisualCondition activation(java.util.Map<String, Object> defaults) {
        var condition = VisualCondition.compile(when == null ? "true" : when,
            defaults);
        for (var name : condition.variables()) {
            if (name.startsWith("extensions."))
                throw new IllegalArgumentException(
                    "Extension activation cannot depend on extension status");
            if (requiredForProcessing && name.startsWith("processors.")
                && (name.endsWith(".running") || name.endsWith(".status")))
                throw new IllegalArgumentException(
                    "A required extension cannot depend on processor activity. Use an input or request flag");
        }
        return condition;
    }

    public Direction facing(Direction controller) {
        return rotate ? controller : Direction.NORTH;
    }

    /**
     * Rotate a displacement about the origin using the same basis as machine
     * models.
     */
    public BlockPos offset(Direction controller) {
        if (!rotate || controller == Direction.NORTH)
            return offset;
        var rotated = MachineFacing.point(controller, offset.getX() + .5,
            offset.getY() + .5, offset.getZ() + .5);
        return BlockPos.containing(rotated);
    }

    /** Whether the part can unload independently of this controller. */
    public boolean crossesChunk(BlockPos origin, Direction controller) {
        var cell = origin.offset(offset(controller));
        return (origin.getX() >> 4) != (cell.getX() >> 4)
            || (origin.getZ() >> 4) != (cell.getZ() >> 4);
    }

    public MachineExtension {
        offset = offset.immutable();
        if (offset.equals(BlockPos.ZERO))
            throw new IllegalArgumentException(
                "Expected a nonzero extension offset");
    }
}
