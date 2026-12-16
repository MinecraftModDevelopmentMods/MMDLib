package zone.moddev.mc.lib.gui.client;

import static zone.moddev.mc.lib.api.automation.AutomationInventory.COLUMNS;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.gui.layout.AutomationLayout;
import zone.moddev.mc.lib.gui.layout.GroupHighlights;
import zone.moddev.mc.lib.gui.layout.GroupOrder;
import zone.moddev.mc.lib.gui.layout.Rect;
import zone.moddev.mc.lib.gui.layout.SideDrawerLayout;
import zone.moddev.mc.lib.gui.model.Element;
import zone.moddev.mc.lib.gui.model.ElementGroup;
import zone.moddev.mc.lib.gui.model.containers.PlayerInventoryElement;
import zone.moddev.mc.lib.gui.runtime.AutomationMenu;
import zone.moddev.mc.lib.gui.runtime.component.BuiltinMenuComponents;

/**
 * Compact inventory-first drawer. Its selector belongs inside the body, not the
 * navigation rail.
 */
public final class SideConfigDrawer extends Drawer {
    private final NativeSlotRenderer nativeSlots = new NativeSlotRenderer();
    private ElementFragment slotFragment;
    private int slotGroup = -1;
    public static final int WIDTH = AutomationLayout.WIDTH,
        RAIL = AutomationLayout.RAIL;
    private final AutomationMenu model;
    private final Minecraft mc = Minecraft.getInstance();
    private final FaceConfigRenderer faces = new FaceConfigRenderer();
    private int verticalOffset, keyboardGroup;
    private ColourButtonBar<Integer> colourBar;
    private final List<Integer> allOrder;
    private List<Integer> displayOrder;
    private final List<String> endpoints;
    private final int header;
    private String current;
    private Rect blockSelector;
    private final Map<String, List<zone.moddev.mc.lib.gui.model.Element>> groupHighlights;
    private final Map<Element, Integer> groupColours = new IdentityHashMap<>();
    private Component tooltip;
    private List<Component> faceTooltip = List.of();
    private Rect body, tab, selector;
    private int lastSelected = -1;

    public SideConfigDrawer(MachineScreen screen,
        zone.moddev.mc.lib.gui.drawer.DrawerDefinition definition) {
        super(screen, definition,
            IconSprite.gui(ResourceLocation.parse("mmdlib:icon_side_config")),
            0x819bc2);
        model = screen.getMenu().components()
            .get(BuiltinMenuComponents.AUTOMATION);
        var groups = model.inventory.groups();
        var associations = groups.stream()
            .map(group -> new ElementGroup(group.id(), group.highlights(),
                Optional.of(new ElementGroup.Members(group.type().id(),
                    group.inventory(), group.members()))))
            .toList();
        var indices = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < groups.size(); i++)
            indices.put(groups.get(i).id(), i);
        var definitionModel = screen.getMenu().bound.screen();
        groupHighlights = GroupHighlights.of(definitionModel, associations);
        for (var element : definitionModel.elements())
            element.associatedGroups(definitionModel, associations).stream()
                .filter(indices::containsKey).findFirst()
                .ifPresent(id -> groupColours.put(element,
                    groups.get(indices.get(id)).colour()));
        allOrder = GroupOrder.of(definitionModel,
            associations.stream().map(ElementGroup::id).toList(),
            element -> element.associatedGroups(definitionModel, associations))
            .stream().map(indices::get).toList();
        endpoints = groups.stream().map(group -> group.endpoint()).distinct()
            .toList();
        header = endpoints.size() == 1 && endpoints.getFirst().isEmpty()
            ? 0
            : 17;
        syncEndpoint();
    }

    private void syncEndpoint() {
        var groups = model.inventory.groups();
        String endpoint = groups.get(model.selected()).endpoint();
        if (endpoint.equals(current))
            return;
        current = endpoint;
        verticalOffset = 0;
        displayOrder = allOrder.stream()
            .filter(i -> groups.get(i).endpoint().equals(endpoint)).toList();
        colourBar = new ColourButtonBar<>(
            displayOrder.stream()
                .map(index -> new ColourButtonBar.Entry<>(index,
                    groups.get(index).colour()))
                .toList(),
            group -> send("select", group, -1, "", 0, ""));
    }

    private boolean send(String kind, int group, int column, String control,
        int entry, String value) {
        if (!model.send(kind, group, column, control, entry, value))
            return false;
        if (kind.equals("close"))
            remember(false, selection());
        else if (kind.equals("select")) {
            activated();
            remember(true, new Selection(model.inventory.group(group).id(), 0));
        }
        return true;
    }

    @Override
    public Optional<Integer> groupColour(Element element) {
        return Optional.ofNullable(groupColours.get(element));
    }

    private Rect panel() {
        return screen.panelBounds();
    }

    private Rect face(int index) {
        return AutomationLayout.face(index).offset(body.x(), body.y() + header);
    }

    private Rect configButton(int local) {
        if (local < COLUMNS)
            return AddonDialog.buttonBelow(module(local));
        return model.inventoryView(model.selected())
            .filterToggleBounds(local - COLUMNS)
            .offset(body.x(), body.y() + header);
    }

    private Rect module(int column) {
        return model.inventoryView(model.selected()).drawerSlotBounds(column)
            .offset(body.x(), body.y() + header);
    }

    private Rect filter(int column) {
        return model.inventoryView(model.selected())
            .drawerSlotBounds(COLUMNS + column)
            .offset(body.x(), body.y() + header);
    }

    private int count() {
        return displayOrder.size();
    }

    public void layout() {
        syncEndpoint();
        Rect panel = panel();
        tab = super.tabBounds();
        boolean hasFilterSlot = false, hasFilter = false;
        for (int c = 0; c < COLUMNS; c++) {
            boolean visible = model.slotVisible(model.selected(), COLUMNS + c);
            hasFilterSlot |= visible;
            hasFilter |= visible && model.button(COLUMNS + c) != null;
        }
        int contentHeight = model.addonsEnabled()
            ? model.inventoryView(model.selected()).contentHeight(hasFilterSlot,
                hasFilter)
            : AutomationLayout.face(RelativeFace.BOTTOM.ordinal()).bottom()
                + AutomationLayout.PADDING;
        if (model.addonsEnabled())
            for (int c = 0; c < COLUMNS; c++)
                if (model.button(c) != null)
                    contentHeight = Math.max(contentHeight,
                        model.inventoryView(model.selected())
                            .drawerSlotBounds(c).bottom() + 16);
        int baseHeight = Math.max(contentHeight + header,
            16 + Math.min(count(), AutomationLayout.SELECTOR_LIMIT)
                * AutomationLayout.SELECTOR_PITCH);
        body = contentBounds(WIDTH, baseHeight,
            SideDrawerLayout.HeightLimit.SCREEN);
        blockSelector = new Rect(body.x() + AutomationLayout.EDITOR_X,
            body.y() + 4, WIDTH - AutomationLayout.EDITOR_X - 4, 13);
        model.position(body.x() - panel.x(), body.y() + header - panel.y());
        syncSlots();
        int shown = Math.max(1,
            Math.min(Math.min(count(), AutomationLayout.SELECTOR_LIMIT),
                (Math.min(baseHeight, body.height()) - 16)
                    / AutomationLayout.SELECTOR_PITCH));
        selector = new Rect(body.x() + 5, body.y() + 8, 14,
            shown * AutomationLayout.SELECTOR_PITCH);
        colourBar.layout(
            screen.layout.region(PlayerInventoryElement.TOOLBAR)
                .map(r -> r.offset(panel.x(), panel.y())).orElse(null),
            model.selected());
        if (lastSelected != model.selected()) {
            int position = displayOrder.indexOf(model.selected());
            if (position < verticalOffset || position >= verticalOffset + shown)
                verticalOffset = Math.max(0, position - shown + 1);
            lastSelected = model.selected();
            keyboardGroup = model.selected();
        }
        verticalOffset = Math.clamp(verticalOffset, 0,
            Math.max(0, count() - shown));
    }

    private void syncSlots() {
        if (!model.open() || !model.addonsEnabled()) {
            if (slotFragment != null)
                slotFragment.removed();
            slotFragment = null;
            slotGroup = -1;
            return;
        }
        int group = model.selected();
        if (slotFragment == null || slotGroup != group) {
            if (slotFragment != null)
                slotFragment.removed();
            var inventory = model.inventoryView(group);
            slotFragment = new ElementFragment(inventory, WIDTH,
                new ElementFragment.Host() {
                    public ResourceLocation screenId() {
                        return screen.getMenu().bound.screen().id();
                    }

                    public boolean visible(
                        zone.moddev.mc.lib.gui.model.Element element) {
                        return model.visible(group, element);
                    }

                    public Object value(
                        zone.moddev.mc.lib.gui.model.Element element,
                        boolean maximum) {
                        return model.drawerValue(group, element, maximum);
                    }

                    public ItemStack contents(
                        zone.moddev.mc.lib.gui.model.elements.SlotElement slot) {
                        return screen.getMenu().slot(slot).getItem().copy();
                    }

                    public ItemStack hint(
                        zone.moddev.mc.lib.gui.model.elements.SlotElement slot) {
                        return screen.getMenu().slotHint(slot);
                    }

                    public zone.moddev.mc.lib.machine.inventory.SlotPlan reservation(
                        zone.moddev.mc.lib.gui.model.elements.SlotElement slot) {
                        return screen.getMenu()
                            .reservationPlan(screen.getMenu().slotIndex(slot));
                    }

                    public List<Component> serverTooltip(
                        zone.moddev.mc.lib.gui.model.Element element) {
                        return screen.getMenu().components().requireCapability(
                            zone.moddev.mc.lib.gui.runtime.component.ServerTooltips.class)
                            .lines(element);
                    }

                    public ItemStack carried() {
                        return screen.getMenu().getCarried().copy();
                    }
                });
            slotGroup = group;
        }
        slotFragment.place(body.x(), body.y() + header, body);
    }

    private void swatch(GuiGraphics g, Rect r, int group, int mx, int my) {
        boolean selected = model.selected() == group && model.open();
        g.fill(r.x(), r.y(), r.right(), r.bottom(),
            selected ? 0xffeeeeee : 0xff555555);
        int border = selected ? 2 : 1;
        g.fill(r.x() + border, r.y() + border, r.right() - border,
            r.bottom() - border,
            model.inventory.group(group).available()
                ? 0xff000000 | model.inventory.group(group).colour()
                : 0xff777777);
        if (r.contains(mx, my)) {
            tooltip = model.inventory.group(group).name();
            highlight(g, group);
        }
    }

    public void render(GuiGraphics g, int mx, int my) {
        layout();
        tooltip = null;
        faceTooltip = List.of();
        drawFrame(g, tab, body, model.open());
        if (tab.contains(mx, my))
            tooltip = Component.translatable("screen.mmdlib.automation.open");
        int hoveredGroup = colourBar.render(g, mx, my, model.open()).orElse(-1);
        if (hoveredGroup >= 0) {
            tooltip = model.inventory.group(hoveredGroup).name();
            highlight(g, hoveredGroup);
        }
        if (!model.open())
            return;
        if (header != 0)
            drawBlockSelector(g, mx, my);
        g.fill(body.x() + AutomationLayout.SELECTOR_WIDTH, body.y() + 5,
            body.x() + AutomationLayout.SELECTOR_WIDTH + 1, body.bottom() - 5,
            0xff526788);
        int shown = selector.height() / AutomationLayout.SELECTOR_PITCH;
        for (int i = 0; i < shown && verticalOffset + i < count(); i++)
            swatch(g,
                new Rect(selector.x(),
                    selector.y() + i * AutomationLayout.SELECTOR_PITCH, 14, 14),
                displayOrder.get(verticalOffset + i), mx, my);
        if (count() > shown) {
            arrow(g, new Rect(selector.x() + 3, body.y() + 1, 8, 6), false,
                true);
            arrow(g, new Rect(selector.x() + 3, selector.bottom() + 1, 8, 6),
                true, true);
        }
        for (int f = 0; f < 6; f++)
            drawFace(g, f, mx, my);
        for (int c = 0; model.addonsEnabled() && c < COLUMNS; c++) {
            if (model.slotVisible(model.selected(), COLUMNS + c)) {
                var f = filter(c);
                g.fill(f.x() + 6, module(c).bottom(), f.x() + 7, f.y(),
                    0xff425878);
            }
        }
        for (int local = 0; model.addonsEnabled()
            && local < 2 * COLUMNS; local++) {
            var button = model.button(local);
            if (button == null)
                continue;
            var toggle = configButton(local);
            AddonDialog.drawButton(g, toggle, mx, my, button.colour());
            if (toggle.contains(mx, my))
                tooltip = button.tooltip();
        }
        if (slotFragment != null)
            slotFragment.render(g, mx, my);
        if (model.open())
            highlight(g, model.selected());
    }

    private void highlight(GuiGraphics g, int group) {
        var selected = model.inventory.group(group);
        for (var element : groupHighlights.get(selected.id()))
            screen.presentation().highlight(g, element,
                ElementHighlight.emphasis(0xff000000 | selected.colour()));
    }

    private void drawBlockSelector(GuiGraphics g, int mx, int my) {
        var r = blockSelector;
        boolean hover = r.contains(mx, my);
        boolean multiple = endpoints.size() > 1;
        var label = current.isEmpty()
            ? Component.translatable("screen.mmdlib.automation.controller")
            : Component.literal(current.replace('_', ' '));
        boolean online = model.inventory.group(model.selected()).available();
        g.fill(r.x(), r.y(), r.right(), r.bottom(),
            hover && multiple ? 0xff526788 : 0xff354965);
        if (multiple) {
            arrow(g, new Rect(r.x() + 3, r.y() + 3, 4, 7), false, false);
            arrow(g, new Rect(r.right() - 6, r.y() + 3, 4, 7), true, false);
        }
        g.drawCenteredString(mc.font,
            mc.font.plainSubstrByWidth(label.getString(), r.width() - 16),
            r.x() + r.width() / 2, r.y() + 3, online ? 0xffffff : 0xaaaaaa);
        if (hover)
            tooltip = online
                ? label
                : Component.translatable("screen.mmdlib.automation.inactive",
                    label);
    }

    private void drawFace(GuiGraphics g, int index, int mx, int my) {
        var r = face(index);
        var mode = model.mode(model.selected(), index);
        var relative = RelativeFace.values()[index];
        var group = model.inventory.group(model.selected());
        boolean available = group.available()
            && model.faceAvailable(model.selected(), index);
        if (!available) {
            FaceConfigRenderer.unavailable(g, r);
            if (r.contains(mx, my))
                faceTooltip = List.of(
                    Component.translatable(
                        "screen.mmdlib.face." + relative.getSerializedName()),
                    Component.translatable("screen.mmdlib.face.unavailable"));
            return;
        }
        var host = screen.getMenu().blockEntity;
        var pos = group.origin(host.getBlockPos())
            .relative(group.world(relative));
        var level = host.getLevel();
        var neighbour = faces.draw(g, r,
            level != null && level.hasChunkAt(pos)
                ? level.getBlockState(pos)
                : null,
            mode.canInsert(), mode.canExtract());
        if (r.contains(mx, my))
            faceTooltip = List.of(
                Component.translatable(
                    "screen.mmdlib.face." + relative.getSerializedName()),
                neighbour,
                Component.translatable(available
                    ? "screen.mmdlib.mode." + mode.getSerializedName()
                    : "screen.mmdlib.face.unavailable"));
    }

    public Rect tabBounds() {
        layout();
        return tab;
    }

    public boolean open() {
        return model.open();
    }

    public boolean pending() {
        return model.pending();
    }

    public void close() {
        if (model.open() && !model.pending())
            model.send("close", model.selected(), -1, "", 0, "");
    }

    public Selection selection() {
        return new Selection(model.inventory.group(model.selected()).id(), 0);
    }

    public boolean restore(Selection selection) {
        if (pending())
            return false;
        int group = model.inventory.index(selection.key());
        var initial = model.inventory.group(model.selected()).endpoint();
        if (group < 0 || !initial.isEmpty()
            && !initial.equals(model.inventory.group(group).endpoint()))
            group = model.selected();
        if (!model.send("select", group, -1, "", 0, ""))
            return false;
        activated();
        return true;
    }

    public void tick() {
        if (open() && !pending())
            activated();
        layout();
        if (slotFragment != null)
            slotFragment.tick();
    }

    public void resized() {
        if (slotFragment != null)
            slotFragment.cancelInteraction();
    }

    private static void arrow(GuiGraphics g, Rect r, boolean forward,
        boolean vertical) {
        for (int i = 0; i < 3; i++) {
            int d = forward ? i : 2 - i;
            if (vertical)
                g.fill(r.x() + i, r.y() + d, r.right() - i, r.y() + d + 1,
                    0xffeeeeee);
            else
                g.fill(r.x() + d, r.y() + i, r.x() + d + 1, r.bottom() - i,
                    0xffeeeeee);
        }
    }

    public void tooltip(GuiGraphics g, int mx, int my) {
        if (!faceTooltip.isEmpty())
            g.renderComponentTooltip(mc.font, faceTooltip, mx, my);
        else if (tooltip != null)
            g.renderTooltip(mc.font, tooltip, mx, my);
        else if (slotFragment != null) {
            var hit = slotAt(mx, my);
            if (hit != null && hit.hasItem())
                return;
            var rows = hit == null
                ? slotFragment.tooltip(mx, my)
                : slotFragment.tooltip(model.slotElement(hit.index), mx, my);
            if (!rows.isEmpty())
                g.renderComponentTooltip(mc.font, rows, mx, my);
        }
    }

    private net.minecraft.world.inventory.Slot slotAt(double x, double y) {
        if (slotFragment == null || !body.contains(x, y))
            return null;
        var slot = screen.nativeSlotAt(x, y);
        if (slot == null)
            return null;
        var element = model.slotElement(slot.index);
        return element != null && model.visible(model.selected(), element)
            ? slot
            : null;
    }

    @Override
    public Optional<List<Component>> nativeTooltip(
        net.minecraft.world.inventory.Slot slot, List<Component> vanilla, int x,
        int y) {
        layout();
        if (slot == null || slotAt(x, y) != slot)
            return Optional.empty();
        var element = model.slotElement(slot.index);
        return Optional
            .of(nativeSlots.itemTooltip(screen.getMenu().nativeSlots(), slot,
                element, vanilla, e -> slotFragment.tooltip(e, x, y)));
    }

    public List<Rect> exclusions() {
        layout();
        var result = new ArrayList<Rect>();
        result.add(model.open() ? SideDrawerLayout.rail(tab, body) : tab);
        if (model.open()) {
            result.add(body);
        }
        return result;
    }

    public boolean contains(double x, double y) {
        layout();
        return tab.contains(x, y) || model.open() && (body.contains(x, y)
            || SideDrawerLayout.rail(tab, body).contains(x, y));
    }

    /**
     * Returns true only for controls/background. Real item slots must reach
     * vanilla handling.
     */
    public boolean click(double x, double y, int button) {
        layout();
        selectorFocused = false;
        if (button > 1)
            return false;
        if (tab.contains(x, y)) {
            send(model.open() ? "close" : "select", model.selected(), -1, "", 0,
                "");
            return true;
        }
        if (model.open() && header != 0 && blockSelector.contains(x, y)) {
            if (endpoints.size() > 1) {
                int step = button == 1
                    || x < blockSelector.x() + blockSelector.width() / 2
                        ? -1
                        : 1;
                String next = endpoints.get(Math.floorMod(
                    endpoints.indexOf(current) + step, endpoints.size()));
                int index = allOrder.stream()
                    .filter(
                        i -> model.inventory.group(i).endpoint().equals(next))
                    .findFirst().orElseThrow();
                send("select", index, -1, "", 0, "");
            }
            return true;
        }
        if (colourBar.click(x, y))
            return true;
        if (!model.open())
            return false;
        if (SideDrawerLayout.rail(tab, body).contains(x, y)
            && !screen.drawers().tabContains(x, y))
            return true;
        if (x >= body.x() + 2 && x < body.x() + AutomationLayout.SELECTOR_WIDTH
            && y >= body.y() && y < selector.bottom() + 8) {
            int shown = selector.height() / AutomationLayout.SELECTOR_PITCH;
            if (y < selector.y())
                verticalOffset = Math.max(0, verticalOffset - 1);
            else if (y >= selector.bottom())
                verticalOffset = Math.min(Math.max(0, count() - shown),
                    verticalOffset + 1);
            else {
                int index = verticalOffset + ((int) y - selector.y())
                    / AutomationLayout.SELECTOR_PITCH;
                if (index < count())
                    send("select", displayOrder.get(index), -1, "", 0, "");
            }
            return true;
        }
        for (int f = 0; f < 6; f++)
            if (face(f).contains(x, y)) {
                var group = model.inventory.group(model.selected());
                if (!group.available() || !group.sides().configurable()
                    || !model.faceAvailable(model.selected(), f))
                    return true;
                send("face", model.selected(), -1,
                    model.mode(model.selected(), f).name(), f,
                    button == 1 ? "reverse" : "");
                return true;
            }
        for (int local = 0; model.addonsEnabled()
            && local < 2 * COLUMNS; local++) {
            if (model.button(local) != null
                && configButton(local).contains(x, y)) {
                send("editor", model.selected(), local, "", 0, "");
                return true;
            }
        }
        if (slotAt(x, y) != null)
            return false;
        if (body.contains(x, y))
            return true;
        return false;
    }

    public boolean scroll(double x, double y, double amount) {
        layout();
        if (model.open() && x >= body.x()
            && x < body.x() + AutomationLayout.EDITOR_X && y >= body.y()
            && y < selector.bottom() + 8) {
            verticalOffset += (int) -amount;
            return true;
        }
        if (colourBar.scroll(x, y, amount))
            return true;
        return false;
    }

    public boolean key(int key, int scan, int modifiers) {
        layout();
        if (model.open() && key == 256) {
            send(model.editor() >= 0 ? "collapse" : "close", model.selected(),
                -1, "", 0, "");
            return true;
        }
        if (key == 295) { // F6 moves to the inventory selector; arrows move
                          // between inventories.
            keyboardGroup = model.selected();
            selectorFocused = true;
            narrateSelection();
            return true;
        }
        if (selectorFocused
            && (key == 264 || key == 265 || key == 262 || key == 263)) {
            keyboardGroup = displayOrder
                .get(Math.floorMod(displayOrder.indexOf(keyboardGroup)
                    + (key == 264 || key == 262 ? 1 : -1), count()));
            send("select", keyboardGroup, -1, "", 0, "");
            narrateSelection();
            return true;
        }
        if (selectorFocused && (key == 257 || key == 335)) {
            send("select", keyboardGroup, -1, "", 0, "");
            return true;
        }
        return false;
    }

    public void mouseMoved(double x, double y) {
        layout();
        if (slotFragment != null)
            slotFragment.mouseMoved(x, y);
    }

    private boolean selectorFocused;

    private void narrateSelection() {
        mc.getNarrator().sayNow(model.inventory.group(keyboardGroup).name());
    }

    public void removed() {
        if (slotFragment != null)
            slotFragment.removed();
        slotFragment = null;
        slotGroup = -1;
    }
}
