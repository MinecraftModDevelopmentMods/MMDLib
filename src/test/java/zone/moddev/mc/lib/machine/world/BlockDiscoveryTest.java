package zone.moddev.mc.lib.machine.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import net.minecraft.core.BlockPos;

import org.junit.jupiter.api.Test;

class BlockDiscoveryTest {
    private final BlockPos root = BlockPos.ZERO;
    private final Set<BlockPos> vein = Set.of(root, root.above().east());

    @Test
    void diagonalBranchesAreOptional() {
        var ore = new BlockDiscovery(BlockDiscovery.FACES, 2, 60);
        var tree = new BlockDiscovery(BlockDiscovery.TOUCHING, 2, 60);
        assertEquals(Set.of(root),
            ore.search(root, p -> true, p -> true, vein::contains).blocks());
        assertEquals(vein,
            tree.search(root, p -> true, p -> true, vein::contains).blocks());
        assertEquals(Set.of(root),
            tree.search(root, p -> p.getY() == 0, p -> true, vein::contains)
                .blocks());
    }

    @Test
    void partialResultsNeverReportSuccess() {
        var scan = new BlockDiscovery(BlockDiscovery.FACES, 1, 7);
        assertEquals(BlockDiscovery.Status.UNLOADED,
            scan.search(root, p -> true, root::equals, p -> {
                assertEquals(root, p);
                return true;
            }).status());
        assertEquals(BlockDiscovery.Status.BLOCK_LIMIT,
            scan.search(root, p -> true, p -> true, p -> true).status());
        assertEquals(BlockDiscovery.Status.VISIT_LIMIT,
            new BlockDiscovery(BlockDiscovery.FACES, 10, 3)
                .search(root, p -> true, p -> true, p -> true).status());
    }
}
