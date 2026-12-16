package zone.moddev.mc.lib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

class WorldLinkTest {
    @Test
    void displacedSegmentsMeetAndRetainBothEndpoints() {
        var link = new WorldLink(new Vec3(1, 2, 3), new Vec3(7, 2, 3));
        var lines = new ArrayList<WorldLink>();
        link.segments(3, p -> p.add(0, 1, 0), lines::add);
        assertEquals(3, lines.size());
        assertEquals(link.start(), lines.getFirst().start());
        assertEquals(new Vec3(3, 3, 3), lines.getFirst().end());
        assertEquals(lines.getFirst().end(), lines.get(1).start());
        assertEquals(lines.get(1).end(), lines.getLast().start());
        assertEquals(link.end(), lines.getLast().end());
        assertThrows(IllegalArgumentException.class,
            () -> link.segments(0, p -> p, lines::add));
    }
}
