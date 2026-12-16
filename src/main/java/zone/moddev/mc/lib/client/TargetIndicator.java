package zone.moddev.mc.lib.client;

import java.util.Optional;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Resolve a visual target without loading chunks or changing the machine's
 * authoritative target.
 */
public final class TargetIndicator {
    private TargetIndicator() {
    }

    public static Vec3 entityCenter(Level level, int id, Vec3 fallback,
        float partialTick) {
        var entity = level.getEntity(id);
        return entity == null || !entity.isAlive()
            ? fallback
            : entity.getPosition(partialTick).add(0, entity.getBbHeight() / 2.0,
                0);
    }

    /** Highest solid or fluid surface at the selected block. */
    public static Optional<Vec3> surface(Level level, BlockPos pos,
        double clearance) {
        if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos))
            return Optional.empty();
        var state = level.getBlockState(pos);
        var shape = state.getShape(level, pos);
        double height = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
        var fluid = state.getFluidState();
        if (!fluid.isEmpty())
            height = Math.max(height, fluid.getHeight(level, pos));
        return height <= 0
            ? Optional.empty()
            : Optional
                .of(Vec3.atBottomCenterOf(pos).add(0, height + clearance, 0));
    }

    /**
     * Emit evenly spaced samples including both endpoints. Cap the work for
     * distant targets.
     */
    public static void trail(WorldLink link, double samplesPerBlock,
        int maxSegments, Consumer<Vec3> emit) {
        if (!Double.isFinite(samplesPerBlock) || samplesPerBlock <= 0
            || maxSegments < 1)
            throw new IllegalArgumentException(
                "Invalid trail density or limit");
        double distance = link.start().distanceTo(link.end());
        emit.accept(link.start());
        if (distance == 0)
            return;
        int count = Math.clamp((int) Math.ceil(distance * samplesPerBlock),
            Math.min(2, maxSegments), maxSegments);
        for (int i = 1; i < count; i++)
            emit.accept(link.point((double) i / count));
        emit.accept(link.end());
    }
}
