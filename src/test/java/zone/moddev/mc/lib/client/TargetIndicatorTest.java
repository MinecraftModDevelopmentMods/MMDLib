package zone.moddev.mc.lib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

class TargetIndicatorTest {
    @Test
    void particleTrailIncludesBothEndsAndRespectsBudget() {
        var samples = new ArrayList<Vec3>();
        var end = new Vec3(100, 0, 0);
        TargetIndicator.trail(new WorldLink(Vec3.ZERO, end), 4, 8,
            samples::add);
        assertEquals(9, samples.size());
        assertEquals(Vec3.ZERO, samples.getFirst());
        assertEquals(end, samples.getLast());
        samples.clear();
        TargetIndicator.trail(new WorldLink(end, end), 4, 8, samples::add);
        assertEquals(1, samples.size());
    }
}
