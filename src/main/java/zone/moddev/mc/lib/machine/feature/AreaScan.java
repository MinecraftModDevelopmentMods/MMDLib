package zone.moddev.mc.lib.machine.feature;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * One incremental pass. Store immutable positions or UUIDs and revalidate them
 * before work. Invalidate when the area, filters or relevant chunks change.
 */
public final class AreaScan<T> {
    private final WorkingArea area;
    private final BlockPos origin;
    private final Direction front;
    private final Set<T> matches = new LinkedHashSet<>();
    private int cursor;
    public AreaScan(WorkingArea area, BlockPos origin, Direction front) {
        this.area = area;
        this.origin = origin.immutable();
        this.front = front;
    }
    public void invalidate() {
        matches.clear();
        cursor = 0;
    }
    public boolean complete() {
        return cursor == area.size();
    }
    public Set<T> results() {
        return Set.copyOf(matches);
    }
    /** Budget counts visited coordinates, including unloaded ones. */
    public int advance(int budget, Predicate<BlockPos> loaded,
        Function<BlockPos, ? extends Iterable<T>> query) {
        if (budget < 0)
            throw new IllegalArgumentException();
        int visited = 0;
        while (visited < budget && !complete()) {
            var pos = area.blockAt(origin, front, cursor++);
            visited++;
            if (loaded.test(pos))
                query.apply(pos).forEach(matches::add);
        }
        return visited;
    }
    public static int blocks(AreaScan<BlockPos> scan, Level level, int budget,
        Predicate<BlockPos> matches) {
        return scan.advance(budget, level::hasChunkAt,
            pos -> matches.test(pos) ? Set.of(pos) : Set.of());
    }
    /**
     * Snapshot intersecting entities in one loaded-only spatial query,
     * preserving world order.
     */
    public static <E extends Entity> java.util.List<UUID> snapshot(Level level,
        AABB bounds, Class<E> type, Predicate<E> matches) {
        return level
            .getEntitiesOfClass(type, bounds,
                e -> level.hasChunkAt(e.blockPosition()) && matches.test(e))
            .stream().map(Entity::getUUID).toList();
    }
    public static <E extends Entity> int entities(AreaScan<UUID> scan,
        Level level, int budget, Class<E> type, Predicate<E> matches) {
        return scan.advance(budget, level::hasChunkAt,
            pos -> level
                .getEntitiesOfClass(type, new AABB(pos),
                    e -> e.blockPosition().equals(pos) && matches.test(e))
                .stream().map(Entity::getUUID).toList());
    }
}
