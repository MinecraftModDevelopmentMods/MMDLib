package zone.moddev.mc.lib.machine.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import zone.moddev.mc.lib.client.WorldItemRenderer;
import zone.moddev.mc.lib.machine.definition.ItemDisplay;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;

/** Shared item renderer driven by a tracking variable or a slot preview. */
final class MachineItemDisplay
    implements BlockEntityRenderer<DefinedMachineEntity> {
    private final ItemDisplay display;

    MachineItemDisplay(ItemDisplay display) {
        this.display = display;
    }

    static ItemStack item(Object value) {
        if (value instanceof ItemStack stack)
            return stack.copyWithCount(1);
        if (value instanceof String name && !name.isEmpty()) {
            var id = ResourceLocation.tryParse(name);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id))
                return new ItemStack(BuiltInRegistries.ITEM.get(id));
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void render(DefinedMachineEntity machine, float partialTick,
        PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        renderAt(machine, partialTick, pose, buffers, light, overlay,
            machine.getBlockPos(), machine.facing());
    }
    void renderAt(DefinedMachineEntity machine, float partialTick,
        PoseStack pose, MultiBufferSource buffers, int light, int overlay,
        net.minecraft.core.BlockPos origin,
        net.minecraft.core.Direction facing) {
        var stack = display.slot() >= 0
            ? machine.displayPreview(display.slot())
            : item(display.variable().read(machine));
        var level = machine.getLevel();
        if (stack.isEmpty() || level == null)
            return;
        var center = display.offset(facing);
        if (display.mode() == ItemDisplay.Mode.PEDESTAL) {
            var time = level.getGameTime();
            double phase = (time % display.bobTicks() + partialTick)
                / display.bobTicks();
            center = center.add(0,
                display.bob() * Math.sin(phase * Math.PI * 2), 0);
            float yaw = facing.getAxis().isVertical() ? 0 : -facing.toYRot();
            if (display.spinTicks() > 0)
                yaw += 360f * ((time % display.spinTicks()) + partialTick)
                    / display.spinTicks();
            var pos = origin.above((int) Math.floor(center.y));
            if (!level.isOutsideBuildHeight(pos))
                light = LevelRenderer.getLightColor(level, pos);
            WorldItemRenderer.pedestal(stack, level, pose, buffers, light,
                overlay, center, yaw, display.width(), display.height(),
                display.emissive());
        } else {
            light = LevelRenderer.getLightColor(level, origin.relative(facing));
            WorldItemRenderer.overlay(stack, level, pose, buffers, light,
                overlay, center, facing, display.width(), display.height(),
                .001f, display.emissive());
        }
    }
}
