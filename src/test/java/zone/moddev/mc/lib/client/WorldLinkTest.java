package zone.moddev.mc.lib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.world.phys.Vec3;

import org.joml.Matrix4f;

import org.junit.jupiter.api.Test;

class WorldLinkTest {
    @Test
    void tubeFacesPointOutwardsInBothDirections() {
        var start = new Vec3(1, 2, 3);
        var end = new Vec3(1, 2, 7);
        var u = new Vec3(1, 0, 0);
        var v = new Vec3(0, .5, 0);
        var pose = new Matrix4f();
        for (var link : List.of(new WorldLink(start, end),
            new WorldLink(end, start))) {
            var radius = new Positions();
            link.tube(radius, pose, 1, -1);
            radius.assertOutward(link);
            var fixed = new Positions();
            link.tube(fixed, pose, u, v, -1);
            fixed.assertOutward(link);
        }
    }

    private static final class Positions implements VertexConsumer {
        private final List<Vec3> points = new ArrayList<>();

        void assertOutward(WorldLink link) {
            assertEquals(16, points.size());
            var center = link.point(.5);
            for (int i = 0; i < points.size(); i += 4) {
                var a = points.get(i);
                var b = points.get(i + 1);
                var c = points.get(i + 2);
                var d = points.get(i + 3);
                var outward = a.subtract(center);
                assertTrue(b.subtract(a).cross(c.subtract(a)).dot(outward) > 0);
                assertTrue(c.subtract(a).cross(d.subtract(a)).dot(outward) > 0);
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            points.add(new Vec3(x, y, z));
            return this;
        }
        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }
        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }
        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }
        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }
        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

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
