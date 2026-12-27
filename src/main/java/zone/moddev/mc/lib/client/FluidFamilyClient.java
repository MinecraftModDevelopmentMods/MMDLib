package zone.moddev.mc.lib.client;

import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.model.DynamicFluidContainerModel;

import zone.moddev.mc.lib.machine.neoforge.FluidFamilies;

public final class FluidFamilyClient {
    private FluidFamilyClient() {
    }

    public static void extensions(RegisterClientExtensionsEvent event,
        FluidFamilies.Family fluid, ResourceLocation still,
        ResourceLocation flowing) {
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return still;
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return flowing;
            }

            @Override
            public int getTintColor() {
                return fluid.tint;
            }
        }, fluid.type);
    }

    public static void bucketColors(RegisterColorHandlersEvent.Item event,
        FluidFamilies fluids) {
        for (var family : fluids.entries())
            event.register(new DynamicFluidContainerModel.Colors(),
                family.bucket.get());
    }

    public static void translucent(FluidFamilies fluids) {
        for (var fluid : fluids.entries()) {
            ItemBlockRenderTypes.setRenderLayer(fluid.source.get(),
                RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(fluid.flowing.get(),
                RenderType.translucent());
        }
    }
}
