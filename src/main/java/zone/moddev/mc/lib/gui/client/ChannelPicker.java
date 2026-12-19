package zone.moddev.mc.lib.gui.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

import zone.moddev.mc.lib.gui.layout.Rect;

/** Shared dye palette for installed and held add-ons. */
public record ChannelPicker(int x, int y, int pitch, int columns) {
    public ChannelPicker(int x, int y, int pitch) {
        this(x, y, pitch, 8);
    }

    public ChannelPicker {
        if (columns < 1 || columns > 8)
            throw new IllegalArgumentException("Invalid palette columns");
    }
    private static final List<DyeColor> COLOURS = List.of(DyeColor.WHITE,
        DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK, DyeColor.BROWN,
        DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME,
        DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.BLUE,
        DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK);

    private Rect cell(int i) {
        return new Rect(x + i % columns * pitch, y + i / columns * pitch,
            pitch - 1, pitch - 1);
    }

    public DyeColor at(double mx, double my) {
        for (int i = 0; i < COLOURS.size(); i++)
            if (cell(i).contains(mx, my))
                return COLOURS.get(i);
        return null;
    }

    public void render(GuiGraphics g, DyeColor selected, int mx, int my) {
        for (int i = 0; i < COLOURS.size(); i++) {
            var r = cell(i);
            var dye = COLOURS.get(i);
            g.fill(r.x(), r.y(), r.right(), r.bottom(),
                0xff000000 | dye.getTextureDiffuseColor());
            g.renderOutline(r.x(), r.y(), r.width(), r.height(),
                r.contains(mx, my) ? 0xffffffff : 0xff292929);
            if (dye == selected) {
                g.renderOutline(r.x() + 1, r.y() + 1, r.width() - 2,
                    r.height() - 2, 0xffffffff);
                g.renderOutline(r.x() + 2, r.y() + 2, r.width() - 4,
                    r.height() - 4, 0xff151515);
            }
        }
    }

    public void tooltip(GuiGraphics g, int mx, int my) {
        var dye = at(mx, my);
        if (dye != null)
            g.renderTooltip(Minecraft.getInstance().font,
                Component.translatable("color.minecraft." + dye.getName()), mx,
                my);
    }
}
