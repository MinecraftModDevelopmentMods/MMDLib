package zone.moddev.mc.lib.machine.world;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bounded, read-only breadth-first discovery. The caller decides whether
 * partial results are useful.
 */
public record BlockDiscovery(List<BlockPos> offsets, int maxBlocks,
    int maxVisited) {
    public static final List<BlockPos> FACES = java.util.Arrays
        .stream(Direction.values())
        .map(direction -> BlockPos.ZERO.relative(direction)).toList();
    public static final List<BlockPos> TOUCHING = BlockPos
        .betweenClosedStream(-1, -1, -1, 1, 1, 1)
        .filter(p -> !p.equals(BlockPos.ZERO)).map(BlockPos::immutable)
        .toList();

    public BlockDiscovery {
        offsets = offsets.stream().map(BlockPos::immutable).distinct().toList();
        if (offsets.isEmpty() || maxBlocks < 1 || maxVisited < 1)
            throw new IllegalArgumentException("Invalid discovery bounds");
    }

    public enum Status {
        COMPLETE, UNLOADED, BLOCK_LIMIT, VISIT_LIMIT
    }
    public record Result(Set<BlockPos> blocks, Status status) {
        public Result {
            blocks = Collections.unmodifiableSet(new LinkedHashSet<>(blocks));
        }
        public boolean complete() {
            return status == Status.COMPLETE;
        }
    }

    /**
     * Outside the supplied region is a hard boundary. Unloaded positions inside
     * it abort the search.
     */
    public Result find(Level level, BlockPos seed, Predicate<BlockPos> region,
        BiPredicate<BlockPos, BlockState> matches) {
        return search(seed,
            p -> !level.isOutsideBuildHeight(p) && region.test(p),
            level::hasChunkAt, p -> matches.test(p, level.getBlockState(p)));
    }

    Result search(BlockPos seed, Predicate<BlockPos> region,
        Predicate<BlockPos> loaded, Predicate<BlockPos> matches) {
        var seen = new HashSet<BlockPos>();
        var blocks = new LinkedHashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(seed.immutable());
        seen.add(seed.immutable());
        while (!queue.isEmpty()) {
            var pos = queue.removeFirst();
            if (!region.test(pos))
                continue;
            if (!loaded.test(pos))
                return new Result(blocks, Status.UNLOADED);
            if (!matches.test(pos))
                continue;
            if (blocks.size() == maxBlocks)
                return new Result(blocks, Status.BLOCK_LIMIT);
            blocks.add(pos);
            for (var delta : offsets) {
                var next = pos.offset(delta);
                if (!seen.add(next))
                    continue;
                if (seen.size() > maxVisited)
                    return new Result(blocks, Status.VISIT_LIMIT);
                queue.addLast(next);
            }
        }
        return new Result(blocks, Status.COMPLETE);
    }
}
