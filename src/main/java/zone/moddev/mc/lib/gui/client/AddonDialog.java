package zone.moddev.mc.lib.gui.client;

import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.api.automation.AddonCapabilities;
import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.gui.layout.Rect;
import zone.moddev.mc.lib.gui.model.Element;
import zone.moddev.mc.lib.gui.model.containers.PlayerInventoryElement;
import zone.moddev.mc.lib.gui.runtime.AddonSession;

/**
 * Floating add-on controls. The machine menu retains its slots, cursor and
 * selection.
 */
public final class AddonDialog {
    private static final int WIDTH = 174, HEADER = 26, PADDING = 8;
    private final MachineScreen screen;
    private final AddonSession session;
    private final Minecraft mc = Minecraft.getInstance();
    private FilterControl root;
    private long identity;
    private int scroll;
    private Rect bounds, back;
    private boolean captured;
    ElementFragment controls;

    AddonDialog(MachineScreen screen, AddonSession session) {
        this.screen = screen;
        this.session = session;
    }

    public static Rect buttonBelow(Rect slot) {
        return new Rect(slot.x(), slot.bottom() + 2, slot.width(), 10);
    }

    public static void drawButton(GuiGraphics g, Rect r, int mx, int my) {
        drawButton(g, r, mx, my, 0);
    }

    /** A zero colour keeps the standard button styling. */
    public static void drawButton(GuiGraphics g, Rect r, int mx, int my,
        int colour) {
        boolean hover = r.contains(mx, my);
        int fill = colour != 0 ? colour : hover ? 0xff507194 : 0xff344964;
        int brightness = 299 * (fill >> 16 & 255) + 587 * (fill >> 8 & 255)
            + 114 * (fill & 255);
        int ink = brightness >= 128000 ? 0xff151515 : 0xffffffff;
        int border = colour == 0
            ? (hover ? 0xffd3ebff : 0xff91a9c7)
            : hover ? ink : 0xff686868;
        g.fill(r.x(), r.y(), r.right(), r.bottom(), fill);
        g.renderOutline(r.x(), r.y(), r.width(), r.height(), border);
        int x = r.x() + r.width() / 2, y = r.y() + r.height() / 2;
        for (int i = -1; i <= 1; i++)
            g.fill(x + 4 * i - 1, y - 1, x + 4 * i + 1, y + 1, ink);
    }

    Rect layout() {
        if (session == null)
            return null;
        var stack = session.editingAddon();
        var provider = AddonCapabilities.configuration(stack);
        if (provider == null) {
            removed();
            return null;
        }
        try {
            var next = provider.controls(stack);
            if (identity != session.addonIdentity() || !next.equals(root)) {
                removed();
                identity = session.addonIdentity();
                root = next;
                var allowed = FilterControl.flatten(root);
                FilterEdits edits = (control, entry, value) -> entry >= 0
                    && entry < 256 && value.length() <= 256
                    && allowed.stream().anyMatch(e -> e == control)
                    && session.submitAddon(control.id(), entry, value);
                controls = new ElementFragment(root, WIDTH - 2 * PADDING,
                    new ElementFragment.Host() {
                        public ResourceLocation screenId() {
                            return screen.getMenu().bound.screen().id();
                        }

                        public Object value(Element element, boolean maximum) {
                            return provider
                                .configuration(session.editingAddon()).copy();
                        }

                        public boolean pending(Element element) {
                            return session.addonPending();
                        }

                        public void hoverChanged(Element element,
                            boolean entered) {
                            ElementHover.dispatch(screen.getMenu(), element,
                                entered);
                        }

                        public ItemStack carried() {
                            return screen.getMenu().getCarried().copy();
                        }

                        public <T> Optional<T> service(Class<T> type) {
                            return type.isInstance(edits)
                                ? Optional.of(type.cast(edits))
                                : Optional.empty();
                        }
                    });
            }
        } catch (RuntimeException invalid) {
            if (root != null)
                zone.moddev.mc.lib.MMDLib.LOGGER.warn("Invalid add-on editor",
                    invalid);
            controls = null;
        }
        var panel = screen.panelBounds();
        int bottom = screen.layout.region(PlayerInventoryElement.INVENTORY)
            .map(r -> screen.guiTop() + r.y() - 4).orElse(panel.bottom() - 4);
        bottom = Math.min(screen.height - 4, bottom);
        int content = controls == null ? 18 : controls.height();
        int height = Math.min(HEADER + content + PADDING,
            Math.max(HEADER + 18 + PADDING, bottom - 4));
        int y = Math.max(4,
            Math.min(bottom - height, (panel.y() + bottom - height) / 2));
        bounds = new Rect((screen.width - WIDTH) / 2, y, WIDTH, height);
        back = new Rect(bounds.right() - 47, bounds.y() + 5, 41, 16);
        int viewport = height - HEADER - PADDING;
        scroll = Math.clamp(scroll, 0, Math.max(0, content - viewport));
        if (controls != null) {
            var clip = new Rect(bounds.x() + PADDING, y + HEADER,
                WIDTH - 2 * PADDING, viewport);
            controls.place(clip.x(), clip.y() - scroll, clip);
        }
        return bounds;
    }

    boolean contains(double x, double y) {
        return bounds != null && bounds.contains(x, y);
    }

    void render(GuiGraphics g, int x, int y) {
        if (bounds == null)
            return;
        var stack = session.editingAddon();
        g.fill(bounds.x() + 2, bounds.y() + 3, bounds.right() + 2,
            bounds.bottom() + 3, 0x78000000);
        ElementDrawing.sprite(g, "panel", bounds);
        g.renderItem(stack, bounds.x() + 6, bounds.y() + 5);
        g.drawString(mc.font,
            mc.font
                .substrByWidth(stack.getHoverName(), back.x() - bounds.x() - 28)
                .getString(),
            bounds.x() + 25, bounds.y() + 9, 0xff303030, false);
        ElementDrawing.sprite(g,
            back.contains(x, y) ? "button_flat_highlighted" : "button_flat",
            back);
        g.drawCenteredString(mc.font, Component.translatable("gui.back"),
            back.x() + back.width() / 2, back.y() + 4, 0xffffffff);
        if (controls == null)
            return;
        controls.render(g, x, y);
        int viewport = bounds.height() - HEADER - PADDING;
        if (controls.height() > viewport) {
            int thumb = Math.max(5, viewport * viewport / controls.height());
            int top = bounds.y() + HEADER
                + scroll * (viewport - thumb) / (controls.height() - viewport);
            g.fill(bounds.right() - 6, top, bounds.right() - 4, top + thumb,
                0xff425878);
        }
        if (!contains(x, y))
            return;
        var cursor = screen.getMenu().getCarried();
        if (!cursor.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 220);
            g.renderItem(cursor, x - 8, y - 8);
            g.renderItemDecorations(mc.font, cursor, x - 8, y - 8);
            g.pose().popPose();
        } else {
            var lines = controls.tooltip(x, y);
            if (!lines.isEmpty())
                g.renderComponentTooltip(mc.font, lines, x, y);
        }
    }

    boolean click(double x, double y, int button) {
        layout();
        if (!contains(x, y)) {
            if (controls != null)
                controls.cancelInteraction();
            return false;
        }
        captured = true;
        if (back.contains(x, y))
            session.closeAddon();
        else if (controls != null)
            controls.click(x, y, button);
        return true;
    }

    boolean pending() {
        return session != null && session.addonPending();
    }

    boolean key(int key, int scan, int modifiers) {
        if (layout() == null)
            return false;
        if (controls != null && controls.key(key, scan, modifiers))
            return true;
        if (key != 256 && !mc.options.keyInventory.matches(key, scan))
            return false;
        session.closeAddon();
        return true;
    }

    boolean scroll(double x, double y, double amount) {
        if (!contains(x, y))
            return false;
        if (controls != null && !controls.scroll(x, y, amount)) {
            scroll -= (int) (amount * 18);
            layout();
        }
        return true;
    }

    boolean release(double x, double y, int button) {
        if (!captured)
            return false;
        captured = false;
        if (controls != null)
            controls.release(x, y, button);
        return true;
    }

    void removed() {
        if (controls != null)
            controls.removed();
        controls = null;
        bounds = null;
        root = null;
        scroll = 0;
    }
}
