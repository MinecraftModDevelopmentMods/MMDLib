package zone.moddev.mc.lib.gui.layout;

/**
 * A rectangle in GUI pixels, relative to the main panel's top-left corner.
 *
 * @param x left edge
 * @param y top edge
 * @param width width
 * @param height height
 */
public record Rect(int x, int y, int width, int height) {
    /** The right edge (exclusive). */
    public int right() {
        return x + width;
    }

    /** The bottom edge (exclusive). */
    public int bottom() {
        return y + height;
    }

    /** Whether the point is inside. */
    public boolean contains(double px, double py) {
        return px >= x && px < right() && py >= y && py < bottom();
    }

    /** Disjoint visible regions after covering part of this rectangle. */
    public java.util.List<Rect> subtract(Rect cover) {
        int left = Math.max(x, cover.x), top = Math.max(y, cover.y);
        int right = Math.min(right(), cover.right()),
            bottom = Math.min(bottom(), cover.bottom());
        if (width <= 0 || height <= 0)
            return java.util.List.of();
        if (right <= left || bottom <= top)
            return java.util.List.of(this);
        var visible = new java.util.ArrayList<Rect>(4);
        if (y < top)
            visible.add(new Rect(x, y, width, top - y));
        if (bottom < bottom())
            visible.add(new Rect(x, bottom, width, bottom() - bottom));
        if (x < left)
            visible.add(new Rect(x, top, left - x, bottom - top));
        if (right < right())
            visible.add(new Rect(right, top, right() - right, bottom - top));
        return java.util.List.copyOf(visible);
    }

    /** This rectangle moved by {@code dx, dy}. */
    public Rect offset(int dx, int dy) {
        return new Rect(x + dx, y + dy, width, height);
    }
}
