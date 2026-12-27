package zone.moddev.mc.lib.gui.layout;

import zone.moddev.mc.lib.gui.model.Edge;

/**
 * Keeps recipes at native scale, expanding beyond the panel for tall rows.
 */
public final class RecipeDrawerLayout {
    public static final int HEADER = 24, FOOTER = 22, INSET = 6;

    private RecipeDrawerLayout() {
    }

    public static Rect body(Edge edge, Rect tab, Rect panel, int screenWidth,
        int screenBottom, int recipeWidth, int rowHeight) {
        int width = Math.max(160, recipeWidth) + 2 * INSET;
        int needed = HEADER + rowHeight + FOOTER;
        boolean expand = needed > panel.height() - 2 * SideDrawerLayout.MARGIN;
        return SideDrawerLayout.topBody(panel, screenWidth, screenBottom, edge,
            tab, width, expand ? needed : panel.height(),
            expand
                ? SideDrawerLayout.HeightLimit.SCREEN
                : SideDrawerLayout.HeightLimit.PANEL,
            SideDrawerLayout.WidthPolicy.INWARD_IF_NEEDED);
    }

    public static Rect content(Rect body) {
        return new Rect(body.x() + INSET, body.y() + HEADER,
            Math.max(0, body.width() - 2 * INSET),
            Math.max(0, body.height() - HEADER - FOOTER));
    }

    public static int pageSize(Rect body, int rowHeight) {
        if (rowHeight <= 0)
            throw new IllegalArgumentException(
                "Recipe row height must be positive");
        return Math.max(1, content(body).height() / rowHeight);
    }

    public static int scrollLimit(Rect body, int recipeHeight) {
        return Math.max(0, recipeHeight - content(body).height());
    }

    public static Rect row(Rect body, int rowHeight, int index, int scroll) {
        return row(body, rowHeight, index, scroll, 0, 0);
    }

    public static Rect row(Rect body, int rowHeight, int index, int scroll,
        int horizontal, int overflow) {
        var viewport = content(body);
        return new Rect(viewport.x() - horizontal,
            viewport.y() + index * rowHeight - scroll,
            viewport.width() + overflow, rowHeight);
    }

    public static Rect horizontalTrack(Rect body) {
        return new Rect(body.x() + 22, content(body).bottom(),
            Math.max(0, body.width() - 44), 5);
    }

    public static Rect horizontalThumb(Rect body, int offset, int overflow) {
        var track = horizontalTrack(body);
        int visible = content(body).width();
        int width = Math.min(track.width(),
            Math.max(5, (int) ((long) track.width() * visible
                / Math.max(1, visible + overflow))));
        int x = track.x() + (int) ((long) offset * (track.width() - width)
            / Math.max(1, overflow));
        return new Rect(x, track.y(), width, track.height());
    }

    public static int horizontalOffset(Rect body, double x, int overflow) {
        var track = horizontalTrack(body);
        int width = horizontalThumb(body, 0, overflow).width();
        double fraction = (x - track.x() - width / 2.0)
            / Math.max(1, track.width() - width);
        return Math.clamp(Math.round(fraction * overflow), 0, overflow);
    }
}
