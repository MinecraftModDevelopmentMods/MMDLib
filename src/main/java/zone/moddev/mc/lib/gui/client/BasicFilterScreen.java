package zone.moddev.mc.lib.gui.client;

import java.util.Optional;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.common.item.BasicFilterMenu;
import zone.moddev.mc.lib.gui.layout.Rect;
import zone.moddev.mc.lib.gui.model.Element;

/**
 * The same editor fragment used in the drawer, above a standalone player
 * inventory.
 */
final class BasicFilterScreen extends AbstractContainerScreen<BasicFilterMenu> {
    private static final ResourceLocation CHEST = ResourceLocation
        .withDefaultNamespace("textures/gui/container/generic_54.png");
    private ElementFragment fragment;
    private int contentHeight;
    private BasicFilterMenu.Viewport viewport;
    private Rect area;

    BasicFilterScreen(BasicFilterMenu menu, Inventory inventory,
        Component title) {
        super(menu, inventory, title);
        titleLabelX = 30;
        titleLabelY = 10;
    }

    private ElementFragment createFragment() {
        FilterEdits edits = (control, index, value) -> {
            int button = menu.button(control, index, value);
            if (button < 0)
                return false;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,
                button);
            return true;
        };
        return new ElementFragment(menu.controls, BasicFilterMenu.WIDTH,
            new ElementFragment.Host() {
                public ResourceLocation screenId() {
                    return menu.editor;
                }
                public Object value(Element element, boolean maximum) {
                    var stack = menu.filter();
                    var provider = AddonCapabilities.configuration(stack);
                    return provider == null
                        ? null
                        : provider.configuration(stack);
                }
                public ItemStack carried() {
                    return menu.getCarried().copy();
                }
                public <T> Optional<T> service(Class<T> type) {
                    return type.isInstance(edits)
                        ? Optional.of(type.cast(edits))
                        : Optional.empty();
                }
            });
    }

    @Override
    protected void init() {
        // A recipe viewer can restore this same screen after removed().
        if (fragment == null)
            fragment = createFragment();
        // Translated labels can wrap a row that fit in the font-free menu
        // layout.
        contentHeight = fragment.height();
        viewport = BasicFilterMenu.Viewport.fit(contentHeight, height,
            viewport == null ? 0 : viewport.scroll());
        imageHeight = viewport.imageHeight();
        inventoryLabelY = 31 + viewport.height();
        menu.positionInventory(viewport.height());
        super.init();
        area = new Rect(leftPos + 9, topPos + 26, BasicFilterMenu.WIDTH,
            viewport.height());
        placeControls();
    }

    private void placeControls() {
        fragment.place(area.x(), area.y() - viewport.scroll(), area);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal,
        double vertical) {
        if (!area.contains(x, y) || vertical == 0)
            return super.mouseScrolled(x, y, horizontal, vertical);
        if (!fragment.scroll(x, y, vertical) && viewport.maxScroll() > 0) {
            int amount = (int) Math.copySign(
                Math.max(1, Math.round(Math.abs(vertical) * 18)), vertical);
            viewport = BasicFilterMenu.Viewport.fit(contentHeight, height,
                viewport.scroll() - amount);
            placeControls();
        }
        return true;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX,
        int mouseY) {
        g.blit(CHEST, leftPos, topPos, 0, 0, imageWidth, 17);
        int bottom = 30 + viewport.height();
        for (int y = 17; y < bottom; y += 10)
            g.blit(CHEST, leftPos, topPos + y, 0, 5, imageWidth,
                Math.min(10, bottom - y));
        g.blit(CHEST, leftPos, topPos + bottom, 0, 126, imageWidth, 96);
        ElementDrawing.sprite(g, "slot",
            new Rect(leftPos + 7, topPos + 5, 18, 18));
        fragment.render(g, mouseX, mouseY);
        if (viewport.maxScroll() > 0) {
            int thumb = Math.min(area.height(),
                Math.max(5, area.height() * area.height() / contentHeight));
            int top = area.y() + viewport.scroll() * (area.height() - thumb)
                / viewport.maxScroll();
            g.fill(area.right() + 1, area.y(), area.right() + 3, area.bottom(),
                0xff8b8b8b);
            g.fill(area.right() + 1, top, area.right() + 3, top + thumb,
                0xff363636);
        }
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partialTick) {
        super.render(g, x, y, partialTick);
        renderTooltip(g, x, y);
        if (menu.getCarried().isEmpty()) {
            var lines = fragment.tooltip(x, y);
            if (!lines.isEmpty())
                g.renderComponentTooltip(font, lines, x, y);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        // The fragment clips hits to its viewport and blurs on a missed press.
        return fragment.click(x, y, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return fragment.release(x, y, button)
            || super.mouseReleased(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return fragment.key(key, scan, modifiers)
            || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        return fragment.keyReleased(key, scan, modifiers)
            || super.keyReleased(key, scan, modifiers);
    }

    @Override
    public void removed() {
        if (fragment != null) {
            fragment.removed();
            fragment = null;
        }
        super.removed();
    }
}
