package zone.moddev.mc.lib.machine.definition;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/** An owned secondary block. Its controller holds all persistent state. */
public record MachineExtension(String id, ResourceLocation block,
    BlockPos offset, boolean rotate, boolean collision, boolean interaction,
    boolean breakController, boolean pickController,
    boolean requiredForPlacement, boolean requiredForProcessing,
    boolean autoRepair, float hardness, String sound,
    MachineAppearance appearance) {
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

    public MachineExtension {
        offset = offset.immutable();
        if (offset.equals(BlockPos.ZERO)
            || offset.distSqr(BlockPos.ZERO) > 128 * 128)
            throw new IllegalArgumentException(
                "Expected a nonzero extension offset within 128 blocks");
    }
}
