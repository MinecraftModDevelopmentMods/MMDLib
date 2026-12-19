package zone.moddev.mc.lib.api.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import org.junit.jupiter.api.Test;

class AreaEffectTest {
    @Test
    void matchesOnlyLiveSourcesWithinTheirOwnBoundsAndGroup() {
        var frame = new AreaEffect.Frame();
        var heat = new AreaEffect<String, Integer>();
        var group = frame.group(heat, "a");
        assertNotSame(group, frame.group(heat, "b"));
        assertNotSame(group,
            frame.group(new AreaEffect<String, Integer>(), "a"));

        var local = new AABB(-17, 0, -1, 16, 5, 1);
        var large = new AABB(-30000000, 0, -30000000, 30000000, 10, 30000000);
        group.sources.add(new AreaEffect.Source<>(null, local, 1, () -> true));
        group.sources.add(new AreaEffect.Source<>(null, large, 2, () -> true));
        group.sources.add(new AreaEffect.Source<>(null, large, 3, () -> false));
        var results = new ArrayList<List<Integer>>();
        for (var pos : List.of(new BlockPos(16, 0, 0), new BlockPos(-17, 0, -1),
            new BlockPos(0, 5, 0), new BlockPos(0, 10, 0),
            new BlockPos(15, 4, 0))) {
            group.target(pos, () -> true, (sources, active) -> results
                .add(sources.stream().map(AreaEffect.Source::value).toList()));
        }
        group.dispatch();
        assertEquals(List.of(List.of(2), List.of(1, 2), List.of(2), List.of(),
            List.of(1, 2)), results);
    }
}
