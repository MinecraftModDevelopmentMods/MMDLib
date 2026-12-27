package zone.moddev.mc.lib.gui.client;

import java.util.IdentityHashMap;
import java.util.Map;

import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.api.capabilities.SideConfig;
import zone.moddev.mc.lib.gui.layout.Rect;

/**
 * Shared neighbour model, tint and direction badges for face configuration
 * drawers.
 */
public final class FaceConfigRenderer {
    private final Minecraft mc = Minecraft.getInstance();
    private final Map<RenderType, RenderType> fadedNeighbours = new IdentityHashMap<>();

    /**
     * A fixed cross distinguishes machine restrictions from player-selected
     * Disabled.
     */
    public static void unavailable(GuiGraphics g, Rect r) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 220);
        g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, 0xff8b8b8b);
        g.renderOutline(r.x(), r.y(), r.width(), r.height(), 0xff777777);
        int size = Math.max(1, Math.min(r.width(), r.height()) / 2);
        int x = r.x() + (r.width() - size) / 2,
            y = r.y() + (r.height() - size) / 2;
        for (int i = 0; i < size; i++) {
            g.fill(x + i, y + i, x + i + 1, y + i + 1, 0xff686868);
            g.fill(x + size - 1 - i, y + i, x + size - i, y + i + 1,
                0xff686868);
        }
        g.pose().popPose();
    }

    /**
     * Draws the six rotated neighbours and returns the selectable face under
     * the pointer.
     */
    public java.util.Optional<RelativeFace> selector(GuiGraphics graphics,
        int x, int y, BlockEntity owner, Direction front, SideConfig sides,
        double mouseX, double mouseY) {
        RelativeFace hit = null;
        for (var face : RelativeFace.values()) {
            var bounds = zone.moddev.mc.lib.gui.layout.AutomationLayout
                .face(face.ordinal()).offset(x - 36, y - 7);
            if (!sides.faceAvailable(face)) {
                unavailable(graphics, bounds);
                continue;
            }
            var mode = sides.get(face);
            render(graphics, bounds, owner, face.toWorld(front),
                mode.canInsert(), mode.canExtract());
            if (bounds.contains(mouseX, mouseY))
                hit = face;
        }
        return java.util.Optional.ofNullable(hit);
    }
    public Component render(GuiGraphics g, Rect r, BlockEntity entity,
        Direction direction, boolean input, boolean output) {
        var level = entity.getLevel();
        var pos = entity.getBlockPos().relative(direction);
        return draw(g, r,
            level != null && level.hasChunkAt(pos)
                ? level.getBlockState(pos)
                : null,
            input, output);
    }
    public Component draw(GuiGraphics g, Rect r,
        net.minecraft.world.level.block.state.BlockState state, boolean input,
        boolean output) {
        boolean disabled = !input && !output;
        g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1,
            disabled ? 0xbf8b8b8b : 0xff8b8b8b);
        // Tint the background before drawing the neighbour so its model keeps
        // its own colours.
        int green = 0xff30e050, orange = 0xffff8a00;
        int greenWash = 0x3830e050, orangeWash = 0x38ff8a00;
        if (input && output) {
            // Pixel-aligned diagonal from top-right to bottom-left, with no
            // overlapping tint seam.
            for (int row = 0; row < r.height() - 2; row++) {
                int split = r.right() - 1 - row;
                int y = r.y() + 1 + row;
                g.fill(r.x() + 1, y, split, y + 1, greenWash);
                g.fill(split, y, r.right() - 1, y + 1, orangeWash);
            }
            g.fill(r.x(), r.y(), r.right() - 1, r.y() + 1, green);
            g.fill(r.x(), r.y() + 1, r.x() + 1, r.bottom() - 1, green);
            g.fill(r.right() - 1, r.y(), r.right(), r.bottom(), orange);
            g.fill(r.x(), r.bottom() - 1, r.right() - 1, r.bottom(), orange);
        } else {
            if (!disabled)
                g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1,
                    input ? greenWash : orangeWash);
            g.renderOutline(r.x(), r.y(), r.width(), r.height(),
                disabled ? 0xbf555555 : input ? green : orange);
        }
        drawNeighbour(g, r, state, disabled);
        // Keep the corner icons above the neighbour model.
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        if (input)
            g.blitSprite(ResourceLocation.parse("mmdlib:side_mode_input"),
                r.x() + 1, r.y() + 1, 7, 7);
        if (output)
            g.blitSprite(ResourceLocation.parse("mmdlib:side_mode_output"),
                r.right() - 8, r.bottom() - 8, 7, 7);
        g.pose().popPose();
        return state == null
            ? Component.translatable("screen.mmdlib.automation.unloaded")
            : state.isAir()
                ? Component.translatable("screen.mmdlib.automation.empty")
                : state.getBlock().getName();
    }
    public void drawNeighbour(GuiGraphics g, Rect r,
        net.minecraft.world.level.block.state.BlockState state,
        boolean disabled) {
        if (state != null && !state.isAir()) {
            g.pose().pushPose();
            try {
                g.flush();
                g.pose().translate(r.x() + 9, r.y() + 9, 150);
                g.pose().scale(7.5f, -7.5f, 7.5f);
                g.pose().mulPose(Axis.XP.rotationDegrees(30));
                g.pose().mulPose(Axis.YP.rotationDegrees(225));
                g.pose().translate(-.5, -.5, -.5);
                mc.getBlockRenderer()
                    .renderSingleBlock(state, g.pose(),
                        disabled
                            ? type -> g.bufferSource()
                                .getBuffer(fadedNeighbours.computeIfAbsent(type,
                                    original -> GhostItems.fade(original,
                                        .75f)))
                            : g.bufferSource(),
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                g.flush();
            } catch (RuntimeException unsupported) {
                // A missing special renderer must not break inventory
                // interaction.
            } finally {
                g.pose().popPose();
            }
        }
    }

}
