package zone.moddev.mc.lib.gui.client;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.gui.layout.Rect;

record DyePaletteBehavior(FilterControl.DyePalette element,
    ElementAccess access) implements ElementBehavior {
    private static ChannelPicker picker(Rect r) {
        int columns = FilterControl.DyePalette.columns(r.width());
        int pitch = FilterControl.DyePalette.PITCH;
        return new ChannelPicker(r.x() + (r.width() - columns * pitch) / 2,
            r.y(), pitch, columns);
    }

    public Click mouseClicked(double x, double y, int button) {
        var dye = picker(access.bounds()).at(x, y);
        if (button != 0 || dye == null)
            return Click.PASS;
        FilterEdits.submit(access, element, dye.getId(), "");
        return Click.CONSUME;
    }

    public List<Component> tooltip(int x, int y) {
        var dye = picker(access.bounds()).at(x, y);
        return dye == null
            ? List.of()
            : List
                .of(Component.translatable("color.minecraft." + dye.getName()));
    }

    static void render(FilterControl.DyePalette element,
        ElementRenderers.Context c) {
        int id = FilterDrawing.configuration(c.value()).getInt(element.id());
        picker(c.bounds()).render(c.graphics(), DyeColor.byId(id), c.mouseX(),
            c.mouseY());
    }
}
