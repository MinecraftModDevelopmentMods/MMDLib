package zone.moddev.mc.lib.machine.feature;
import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import org.junit.jupiter.api.Test;
class AreaScanTest {
    @Test
    void skippedCellsConsumeBudget() {
        var scan = new AreaScan<BlockPos>(new WorkingArea(0, 0, 0, 2, 0, 0),
            BlockPos.ZERO, Direction.NORTH);
        assertEquals(2, scan.advance(2, p -> false, p -> {
            throw new AssertionError();
        }));
        assertEquals(false, scan.complete());
        assertEquals(1, scan.advance(2, p -> true, java.util.List::of));
        assertEquals(1, scan.results().size());
        scan.invalidate();
        assertEquals(0, scan.results().size());
        assertEquals(false, scan.complete());
    }
}
