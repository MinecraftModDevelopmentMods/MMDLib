package zone.moddev.mc.lib.machine.definition;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** An owned secondary block. Its controller holds all persistent state. */
public record MachineExtension(String id, ResourceLocation block,
    BlockPos offset, boolean rotate, boolean collision, boolean interaction,
    boolean breakController, boolean pickController,
    boolean requiredForPlacement, boolean requiredForProcessing,
    boolean autoRepair, float hardness, String sound,
    MachineAppearance appearance) {
    public MachineExtension {
        offset = offset.immutable();
        if (offset.equals(BlockPos.ZERO)
            || offset.distSqr(BlockPos.ZERO) > 128 * 128)
            throw new IllegalArgumentException(
                "Expected a nonzero extension offset within 128 blocks");
    }
}
