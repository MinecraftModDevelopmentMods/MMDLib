package zone.moddev.mc.lib.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Draw an item around a caller-supplied local center. No inventory or animation
 * state is retained.
 */
public final class WorldItemRenderer {
    private WorldItemRenderer() {
    }

    public static void overlay(ItemStack stack, Level level, PoseStack pose,
        MultiBufferSource buffers, int light, int overlay, Vec3 center,
        Direction facing, float width, float height, float depth,
        boolean emissive) {
        if (stack.isEmpty())
            return;
        pose.pushPose();
        try {
            pose.translate(center.x, center.y, center.z);
            if (facing.getAxis().isVertical()) {
                pose.mulPose(
                    Axis.YP.rotationDegrees(facing == Direction.UP ? 0 : 180));
                pose.mulPose(
                    Axis.XP.rotationDegrees(facing == Direction.UP ? -90 : 90));
            } else
                pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
            pose.scale(width, height, depth);
            draw(stack, level, pose, buffers, light, overlay, emissive,
                ItemDisplayContext.GUI);
        } finally {
            pose.popPose();
        }
    }

    public static void pedestal(ItemStack stack, Level level, PoseStack pose,
        MultiBufferSource buffers, int light, int overlay, Vec3 center,
        float yaw, float width, float height, boolean emissive) {
        if (stack.isEmpty())
            return;
        pose.pushPose();
        try {
            pose.translate(center.x, center.y, center.z);
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.scale(width, height, width);
            draw(stack, level, pose, buffers, light, overlay, emissive,
                ItemDisplayContext.FIXED);
        } finally {
            pose.popPose();
        }
    }

    private static void draw(ItemStack stack, Level level, PoseStack pose,
        MultiBufferSource buffers, int light, int overlay, boolean emissive,
        ItemDisplayContext context) {
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, context,
            emissive ? LightTexture.FULL_BRIGHT : light, overlay, pose,
            emissive ? EmissiveItemDisplay.buffers(buffers) : buffers, level,
            0);
    }
}
