package zone.moddev.mc.lib.machine.definition;

import java.util.List;
import java.util.Map;

import net.minecraft.resources.ResourceLocation;

import zone.moddev.mc.lib.machine.presentation.ConditionalFaceTexture;
import zone.moddev.mc.lib.machine.presentation.ConditionalModelPart;

/**
 * A single block's appearance, evaluated with the owning machine's variables.
 */
public record MachineAppearance(Map<String, String> textures,
    ResourceLocation baseModel, List<ConditionalModelPart> modelParts,
    List<ConditionalFaceTexture> faceTextures,
    List<MachineBehavior.Shape> shapes, EntityDisplay entityDisplay,
    ItemDisplay itemDisplay, boolean invisible) {
    public MachineAppearance {
        textures = Map.copyOf(textures);
        modelParts = List.copyOf(modelParts);
        faceTextures = List.copyOf(faceTextures);
        shapes = List.copyOf(shapes);
    }
    public boolean conditional() {
        return !modelParts.isEmpty() || !faceTextures.isEmpty();
    }
}
