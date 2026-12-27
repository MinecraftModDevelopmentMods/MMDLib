package zone.moddev.mc.lib.client;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;

import net.neoforged.neoforge.client.NeoForgeRenderTypes;

public final class EmissiveItemDisplay {
    private EmissiveItemDisplay() {
    }

    /**
     * Pass the scoped view to the item renderer. The original buffer source
     * stays unchanged.
     */
    public static MultiBufferSource buffers(MultiBufferSource buffers) {
        return layer -> buffers.getBuffer(unlitLayer(layer));
    }

    private static RenderType unlitLayer(RenderType layer) {
        // Full block light still leaves directional shading on the standard
        // item atlas layers.
        if (layer == Sheets.solidBlockSheet()
            || layer == Sheets.cutoutBlockSheet()
            || layer == Sheets.translucentCullBlockSheet()
            || layer == Sheets.translucentItemSheet()
            || layer == NeoForgeRenderTypes.ITEM_LAYERED_SOLID.get()
            || layer == NeoForgeRenderTypes.ITEM_LAYERED_CUTOUT.get()
            || layer == NeoForgeRenderTypes.ITEM_LAYERED_CUTOUT_MIPPED.get()
            || layer == NeoForgeRenderTypes.ITEM_LAYERED_TRANSLUCENT.get())
            return NeoForgeRenderTypes.ITEM_UNLIT_TRANSLUCENT.get();
        if (layer == NeoForgeRenderTypes.ITEM_UNSORTED_TRANSLUCENT.get())
            return NeoForgeRenderTypes.ITEM_UNSORTED_UNLIT_TRANSLUCENT.get();
        return layer;
    }
}
