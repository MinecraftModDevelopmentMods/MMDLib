package zone.moddev.mc.lib.client;

import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.world.phys.Vec3;

import org.joml.Matrix4f;

/**
 * A directed link in one coordinate system. Supply world coordinates for
 * particles or local coordinates for geometry.
 */
public record WorldLink(Vec3 start, Vec3 end) {
    public Vec3 point(double fraction) {
        return start.lerp(end, fraction);
    }

    /**
     * Partition the link while keeping both endpoints fixed. Each interior
     * point is transformed exactly once.
     */
    public void segments(int count, UnaryOperator<Vec3> interior,
        Consumer<WorldLink> draw) {
        if (count < 1)
            throw new IllegalArgumentException("Expected at least one segment");
        var previous = start;
        for (int i = 1; i < count; i++) {
            var next = interior.apply(point((double) i / count));
            draw.accept(new WorldLink(previous, next));
            previous = next;
        }
        draw.accept(new WorldLink(previous, end));
    }

    /**
     * A quad with independently oriented half-widths at either end, for beams,
     * fans and markers.
     */
    public void ribbon(VertexConsumer out, Matrix4f pose, Vec3 fromHalf,
        Vec3 toHalf, int color) {
        vertex(out, pose, start.subtract(fromHalf), color);
        vertex(out, pose, start.add(fromHalf), color);
        vertex(out, pose, end.add(toHalf), color);
        vertex(out, pose, end.subtract(toHalf), color);
    }

    /** Choose an orthogonal cross section for an arbitrary direction. */
    public void tube(VertexConsumer out, Matrix4f pose, double radius,
        int color) {
        var direction = end.subtract(start).normalize();
        if (direction.lengthSqr() == 0)
            return;
        var axis = Math.abs(direction.y) > .9
            ? new Vec3(0, 0, 1)
            : new Vec3(0, 1, 0);
        var u = direction.cross(axis).normalize().scale(radius);
        tube(out, pose, u, direction.cross(u), color);
    }

    /**
     * Reuse the same two half-axes on successive segments so their corners meet
     * exactly at bends.
     */
    public void tube(VertexConsumer out, Matrix4f pose, Vec3 u, Vec3 v,
        int color) {
        // Each side runs along the link first. Walk the cross section clockwise
        // around that direction so the front faces point outwards, even when
        // callers reuse the same axes on a segment that reverses direction.
        var a = u.scale(-1).subtract(v);
        var b = u.cross(v).dot(end.subtract(start)) > 0
            ? v.subtract(u)
            : u.subtract(v);
        var c = u.add(v);
        var d = b.scale(-1);
        side(out, pose, a, b, color);
        side(out, pose, b, c, color);
        side(out, pose, c, d, color);
        side(out, pose, d, a, color);
    }

    private void side(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b,
        int color) {
        vertex(out, pose, start.add(a), color);
        vertex(out, pose, end.add(a), color);
        vertex(out, pose, end.add(b), color);
        vertex(out, pose, start.add(b), color);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vec3 p,
        int color) {
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
            .setColor(color);
    }
}
