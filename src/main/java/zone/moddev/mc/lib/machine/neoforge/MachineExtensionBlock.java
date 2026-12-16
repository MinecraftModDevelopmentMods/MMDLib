package zone.moddev.mc.lib.machine.neoforge;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.PushReaction;

import zone.moddev.mc.lib.machine.definition.MachineExtension;

/** No block entity, inventory, item or loot table. */
public final class MachineExtensionBlock extends Block {
    private final ResourceLocation controller;
    private final MachineExtension spec;

    MachineExtensionBlock(ResourceLocation controller, MachineExtension spec) {
        super(properties(spec));
        this.controller = controller;
        this.spec = spec;
    }
    public MachineExtension spec() {
        return spec;
    }
    private static Properties properties(MachineExtension spec) {
        var sound = switch (spec.sound()) {
            case "metal" -> SoundType.METAL;
            case "wood" -> SoundType.WOOD;
            case "glass" -> SoundType.GLASS;
            case "wool" -> SoundType.WOOL;
            default -> SoundType.STONE;
        };
        var props = Properties.of().strength(spec.hardness()).sound(sound)
            .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)
            .dynamicShape();
        return spec.collision() ? props : props.noCollission();
    }
}
