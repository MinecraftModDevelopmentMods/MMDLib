package zone.moddev.mc.lib.gui.client.recipe;

import java.util.List;
import java.util.Objects;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import zone.moddev.mc.lib.gui.client.Drawer;
import zone.moddev.mc.lib.gui.client.IconSprite;
import zone.moddev.mc.lib.gui.client.MachineScreen;
import zone.moddev.mc.lib.gui.drawer.DrawerDefinition;
import zone.moddev.mc.lib.gui.layout.RecipeDrawerLayout;
import zone.moddev.mc.lib.gui.layout.Rect;
import zone.moddev.mc.lib.gui.layout.SideDrawerLayout;

/**
 * Native-scale paged recipe drawer; has no JEI dependency or machine-specific
 * policy.
 */
public final class RecipeDrawer extends Drawer {
    private final RecipeCatalog catalog;
    private boolean open;
    private String groupKey = "";
    private int page;
    private int scroll, scrollLimit;
    private int horizontal, overflow;
    private RecipeCatalog.Group group;
    private List<RecipeCatalog.Group> groups = List.of();
    private Rect body = new Rect(0, 0, 0, 0);
    private int rowHeight = 24, pageSize = 1;

    public RecipeDrawer(MachineScreen screen, DrawerDefinition definition,
        RecipeCatalog catalog) {
        super(screen, definition, IconSprite.gui(
            ResourceLocation.fromNamespaceAndPath("mmdlib", "icon_recipes")),
            0x96b9a5);
        this.catalog = Objects.requireNonNull(catalog);
    }

    public boolean open() {
        return open;
    }
    public void close() {
        open = false;
    }
    public void closeLocal() {
        close();
    }
    public Selection selection() {
        return new Selection(groupKey, page);
    }

    public boolean restore(Selection selection) {
        if (screen.drawers().pending(edge()))
            return false;
        groupKey = selection.key().isEmpty()
            ? catalog.initialGroup()
            : selection.key();
        page = selection.offset();
        horizontal = scroll = 0;
        openLocal();
        open = true;
        layout();
        return true;
    }

    private void layout() {
        groups = catalog.groups();
        group = groups.stream().filter(g -> g.key().equals(groupKey))
            .findFirst().orElse(groups.isEmpty() ? null : groups.getFirst());
        String next = group == null ? "" : group.key();
        if (!next.equals(groupKey)) {
            page = 0;
            horizontal = scroll = 0;
        }
        groupKey = next;
        int width = 160;
        rowHeight = 24;
        if (group != null)
            for (var choice : group.choices()) {
                width = Math.max(width, choice.presentation().width());
                rowHeight = Math.max(rowHeight, choice.presentation().height());
            }
        body = RecipeDrawerLayout.body(edge(), allocatedTabBounds(),
            screen.panelBounds(), screen.width, screen.drawerBottom(), width,
            rowHeight);
        pageSize = RecipeDrawerLayout.pageSize(body, rowHeight);
        page = Math.clamp(page, 0, pages() - 1);
        // The tallest choice sets page size, but shorter choices should
        // never scroll through blank space.
        scrollLimit = pageSize == 1 && group != null
            && !group.choices().isEmpty()
                ? RecipeDrawerLayout.scrollLimit(body,
                    group.choices().get(page).presentation().height())
                : 0;
        scroll = Math.min(scroll, scrollLimit);
        overflow = 0;
        if (group != null) {
            int end = Math.min(group.choices().size(), (page + 1) * pageSize);
            int visible = content().width();
            for (int i = page * pageSize; i < end; i++)
                overflow = Math.max(overflow,
                    group.choices().get(i).presentation().width() - visible);
        }
        horizontal = Math.min(horizontal, overflow);
    }

    private int pages() {
        return Math.max(1,
            Math.ceilDiv(group == null ? 0 : group.choices().size(), pageSize));
    }
    public Rect bodyBounds() {
        layout();
        return body;
    }
    public List<RecipeCatalog.Choice> visibleRecipes() {
        layout();
        if (group == null)
            return List.of();
        int start = page * pageSize;
        return group.choices().subList(start,
            Math.min(group.choices().size(), start + pageSize));
    }

    private Rect previousGroup() {
        return new Rect(body.x() + 5, body.y() + 4, 16, 18);
    }
    private Rect nextGroup() {
        return new Rect(body.right() - 21, body.y() + 4, 16, 18);
    }
    private Rect previousPage() {
        return new Rect(body.x() + 5, body.bottom() - 20, 16, 16);
    }
    private Rect nextPage() {
        return new Rect(body.right() - 21, body.bottom() - 20, 16, 16);
    }
    private Rect content() {
        return RecipeDrawerLayout.content(body);
    }

    private Rect row(int index) {
        return RecipeDrawerLayout.row(body, rowHeight, index, scroll,
            horizontal, overflow);
    }

    public void renderForeground(GuiGraphics g, int mx, int my) {
        if (!open)
            return;
        var choices = visibleRecipes();
        drawFrame(g, tabBounds(), body, true);
        var font = Minecraft.getInstance().font;
        g.enableScissor(body.x() + 4, body.y() + 4, body.right() - 4,
            body.bottom() - 4);
        try {
            if (group != null) {
                g.renderItem(group.icon(), body.x() + 24, body.y() + 5);
                g.drawString(font,
                    font.plainSubstrByWidth(group.title().getString(),
                        Math.max(0, body.width() - 68)),
                    body.x() + 44, body.y() + 9, 0xff263e35, false);
            }
            arrow(g, previousGroup(), "<", groups.size() > 1);
            arrow(g, nextGroup(), ">", groups.size() > 1);
            arrow(g, previousPage(), "<", page > 0);
            arrow(g, nextPage(), ">", page + 1 < pages());
            var label = Component.translatable("screen.mmdlib.recipes.page",
                page + 1, pages());
            g.drawString(font, label,
                body.x() + (body.width() - font.width(label)) / 2,
                body.bottom() - 16, 0xff263e35, false);
            var content = content();
            g.enableScissor(content.x(), content.y(), content.right(),
                content.bottom());
            try {
                if (choices.isEmpty())
                    g.drawString(font,
                        Component.translatable("screen.mmdlib.recipes.empty"),
                        content.x(), content.y(), 0xff555555, false);
                for (int i = 0; i < choices.size(); i++) {
                    var row = row(i);
                    if (content.contains(mx, my) && row.contains(mx, my))
                        g.fill(row.x(), row.y(), row.right(), row.bottom(),
                            0x3058bd98);
                    g.pose().pushPose();
                    try {
                        g.pose().translate(row.x(), row.y(), 0);
                        choices.get(i).presentation().draw(g);
                    } finally {
                        g.pose().popPose();
                    }
                }
            } finally {
                g.disableScissor();
            }
            if (overflow > 0) {
                var track = RecipeDrawerLayout.horizontalTrack(body);
                var thumb = RecipeDrawerLayout.horizontalThumb(body, horizontal,
                    overflow);
                g.fill(track.x(), track.y() + 1, track.right(),
                    track.bottom() - 1, 0xff9fa9a2);
                g.fill(thumb.x(), thumb.y() + 1, thumb.right(),
                    thumb.bottom() - 1, 0xff596963);
            }
            if (scrollLimit > 0) {
                int height = content.height();
                int thumb = Math.min(height,
                    Math.max(4, height * height / (height + scrollLimit)));
                int y = content.y()
                    + (int) ((long) scroll * (height - thumb) / scrollLimit);
                g.fill(content.right(), y, content.right() + 2, y + thumb,
                    0xff596963);
            }
        } finally {
            g.disableScissor();
        }
    }

    private static void arrow(GuiGraphics g, Rect r, String text,
        boolean enabled) {
        g.drawString(Minecraft.getInstance().font, text, r.x() + 5, r.y() + 4,
            enabled ? 0xff263e35 : 0xff999999, false);
    }

    public List<Rect> exclusions() {
        if (!open)
            return List.of(tabBounds());
        layout();
        return List.of(tabBounds(), body,
            SideDrawerLayout.rail(tabBounds(), body));
    }
    public boolean contains(double x, double y) {
        if (!open)
            return tabContains(x, y);
        layout();
        return tabContains(x, y) || body.contains(x, y)
            || SideDrawerLayout.rail(tabBounds(), body).contains(x, y)
                && !otherTab(x, y);
    }
    public boolean covers(double x, double y) {
        if (!open)
            return false;
        layout();
        return body.contains(x, y)
            || SideDrawerLayout.rail(tabBounds(), body).contains(x, y);
    }
    public boolean click(double x, double y, int button) {
        if (!contains(x, y))
            return false;
        if (button != 0)
            return true;
        if (tabContains(x, y)) {
            if (open)
                close();
            else
                restore(selection());
        } else if (open) {
            if (previousGroup().contains(x, y))
                changeGroup(-1);
            else if (nextGroup().contains(x, y))
                changeGroup(1);
            else if (previousPage().contains(x, y))
                changePage(-1);
            else if (nextPage().contains(x, y))
                changePage(1);
            else if (overflow > 0
                && RecipeDrawerLayout.horizontalTrack(body).contains(x, y))
                horizontal = RecipeDrawerLayout.horizontalOffset(body, x,
                    overflow);
            else if (content().contains(x, y)) {
                var choices = visibleRecipes();
                int index = (int) (y - row(0).y()) / rowHeight;
                if (index < choices.size()
                    && catalog.select(group, choices.get(index)))
                    close();
            }
        }
        remember(open, selection());
        return true;
    }
    private void changeGroup(int delta) {
        if (groups.isEmpty())
            return;
        groupKey = groups
            .get(Math.floorMod(groups.indexOf(group) + delta, groups.size()))
            .key();
        page = 0;
        horizontal = scroll = 0;
    }

    private void changePage(int delta) {
        int next = Math.clamp(page + delta, 0, pages() - 1);
        if (next != page) {
            page = next;
            horizontal = scroll = 0;
        }
    }

    public boolean scroll(double x, double y, double amount) {
        if (!open)
            return false;
        layout();
        if (!open || !body.contains(x, y))
            return false;
        int direction = amount > 0 ? -1 : amount < 0 ? 1 : 0;
        if (overflow > 0
            && net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
            horizontal = Math.clamp(horizontal + direction * 18, 0, overflow);
            return true;
        }
        int step = Math.clamp(content().height() / 2, 1, 18);
        int next = Math.clamp(scroll + direction * step, 0, scrollLimit);
        if (next != scroll)
            scroll = next;
        else
            changePage(direction);
        remember(true, selection());
        return true;
    }
    public void tooltip(GuiGraphics g, int x, int y) {
        if (open)
            layout();
        List<Component> lines = List.of();
        if (tabContains(x, y))
            lines = List
                .of(Component.translatable("screen.mmdlib.recipes.title"));
        else if (open && content().contains(x, y)) {
            var choices = visibleRecipes();
            int index = (y - row(0).y()) / rowHeight;
            if (index < choices.size()) {
                var bounds = row(index);
                lines = choices.get(index).presentation()
                    .tooltip(x - bounds.x(), y - bounds.y());
            }
        } else if (open && overflow > 0
            && RecipeDrawerLayout.horizontalTrack(body).contains(x, y)) {
            lines = List
                .of(Component.translatable("screen.mmdlib.recipes.pan"));
        } else if (open
            && (previousGroup().contains(x, y) || nextGroup().contains(x, y))) {
            lines = List
                .of(Component.translatable("screen.mmdlib.recipes.group"));
        }
        if (!lines.isEmpty())
            g.renderComponentTooltip(Minecraft.getInstance().font, lines, x, y);
    }
}
