package zone.moddev.mc.lib.machine.definition;

import java.util.List;
import java.util.Optional;

import net.minecraft.resources.ResourceLocation;

/** Optional physical/item policies and a mod-owned processor. */
public record MachineBehavior(ProcessorDeclaration processor, int stackSize,
    boolean noOcclusion, boolean immovable, boolean portable, boolean drawers,
    List<Shape> shapes,
    net.minecraft.resources.ResourceLocation secondaryAction,
    EntityDisplay entityDisplay, ItemDisplay itemDisplay,
    zone.moddev.mc.lib.machine.presentation.VisualizerStyle visualizers,
    String gearboxSlot, String capacitorSlot, List<String> rangeSlots,
    String legacyUpgradeStorage, MachineFacing facing, String comparatorSource,
    List<ProcessorConfiguration> processors,
    List<MachineFeatureDefinition> features, List<MachineExtension> extensions,
    AutomationPorts automation) {
    public MachineBehavior(ProcessorDeclaration processor, int stackSize,
        boolean noOcclusion, boolean immovable, boolean portable,
        boolean drawers, List<Shape> shapes,
        net.minecraft.resources.ResourceLocation secondaryAction,
        EntityDisplay entityDisplay, ItemDisplay itemDisplay,
        zone.moddev.mc.lib.machine.presentation.VisualizerStyle visualizers,
        String gearboxSlot, String capacitorSlot, List<String> rangeSlots,
        String legacyUpgradeStorage, MachineFacing facing,
        String comparatorSource, List<ProcessorConfiguration> processors,
        List<MachineFeatureDefinition> features,
        List<MachineExtension> extensions) {
        this(processor, stackSize, noOcclusion, immovable, portable, drawers,
            shapes, secondaryAction, entityDisplay, itemDisplay, visualizers,
            gearboxSlot, capacitorSlot, rangeSlots, legacyUpgradeStorage,
            facing, comparatorSource, processors, features, extensions,
            AutomationPorts.DEFAULT);
    }
    public MachineBehavior(ProcessorDeclaration processor, int stackSize,
        boolean noOcclusion, boolean immovable, boolean portable,
        boolean drawers, List<Shape> shapes,
        net.minecraft.resources.ResourceLocation secondaryAction,
        EntityDisplay entityDisplay, ItemDisplay itemDisplay,
        zone.moddev.mc.lib.machine.presentation.VisualizerStyle visualizers,
        String gearboxSlot, String capacitorSlot, List<String> rangeSlots,
        String legacyUpgradeStorage, MachineFacing facing,
        String comparatorSource, List<ProcessorConfiguration> processors,
        List<MachineFeatureDefinition> features) {
        this(processor, stackSize, noOcclusion, immovable, portable, drawers,
            shapes, secondaryAction, entityDisplay, itemDisplay, visualizers,
            gearboxSlot, capacitorSlot, rangeSlots, legacyUpgradeStorage,
            facing, comparatorSource, processors, features, List.of());
    }
    public MachineBehavior(ProcessorDeclaration processor, int stackSize,
        boolean noOcclusion, boolean immovable, boolean portable,
        boolean drawers, List<Shape> shapes, ResourceLocation secondaryAction,
        EntityDisplay entityDisplay, ItemDisplay itemDisplay,
        zone.moddev.mc.lib.machine.presentation.VisualizerStyle visualizers,
        String gearboxSlot, String capacitorSlot, List<String> rangeSlots,
        String legacyUpgradeStorage, MachineFacing facing,
        String comparatorSource, List<ProcessorConfiguration> processors) {
        this(processor, stackSize, noOcclusion, immovable, portable, drawers,
            shapes, secondaryAction, entityDisplay, itemDisplay, visualizers,
            gearboxSlot, capacitorSlot, rangeSlots, legacyUpgradeStorage,
            facing, comparatorSource, processors, List.of());
    }

    public Optional<MachineFeatureDefinition> feature(ResourceLocation type) {
        return features.stream().filter(feature -> feature.type().equals(type))
            .findFirst();
    }
    public MachineBehavior(ProcessorDeclaration processor, int stackSize,
        boolean noOcclusion, boolean immovable, boolean portable,
        boolean drawers, List<Shape> shapes,
        net.minecraft.resources.ResourceLocation secondaryAction,
        EntityDisplay entityDisplay, ItemDisplay itemDisplay,
        zone.moddev.mc.lib.machine.presentation.VisualizerStyle visualizers,
        String gearboxSlot, String capacitorSlot, List<String> rangeSlots,
        String legacyUpgradeStorage) {
        this(processor, stackSize, noOcclusion, immovable, portable, drawers,
            shapes, secondaryAction, entityDisplay, itemDisplay, visualizers,
            gearboxSlot, capacitorSlot, rangeSlots, legacyUpgradeStorage,
            MachineFacing.DEFAULT, null, List.of());
    }
    public MachineBehavior(ProcessorDeclaration processor, int stackSize,
        boolean noOcclusion, boolean immovable, boolean portable,
        boolean drawers, List<Shape> shapes,
        net.minecraft.resources.ResourceLocation secondaryAction,
        EntityDisplay entityDisplay, ItemDisplay itemDisplay) {
        this(processor, stackSize, noOcclusion, immovable, portable, drawers,
            shapes, secondaryAction, entityDisplay, itemDisplay,
            zone.moddev.mc.lib.machine.presentation.VisualizerStyle.DEFAULT,
            null, null, List.of(), null);
    }
    public MachineBehavior(ProcessorDeclaration processor, int stackSize,
        boolean noOcclusion, boolean immovable, boolean portable,
        boolean drawers, List<Shape> shapes,
        net.minecraft.resources.ResourceLocation secondaryAction,
        EntityDisplay entityDisplay) {
        this(processor, stackSize, noOcclusion, immovable, portable, drawers,
            shapes, secondaryAction, entityDisplay, null);
    }
    public MachineBehavior(ProcessorDeclaration processor, int stackSize,
        boolean noOcclusion, boolean immovable, boolean portable,
        boolean drawers, List<Shape> shapes,
        net.minecraft.resources.ResourceLocation secondaryAction) {
        this(processor, stackSize, noOcclusion, immovable, portable, drawers,
            shapes, secondaryAction, null);
    }
    public static final MachineBehavior DEFAULT = new MachineBehavior(null, 64,
        false, false, false, true, List.of(), null);
    public MachineBehavior {
        java.util.Objects.requireNonNull(visualizers);
        java.util.Objects.requireNonNull(facing);
        rangeSlots = List.copyOf(rangeSlots);
        processors = List.copyOf(processors);
        features = List.copyOf(features);
        extensions = List.copyOf(extensions);
        java.util.Objects.requireNonNull(automation);
        var extensionIds = new java.util.HashSet<String>();
        for (var extension : extensions)
            if (!extensionIds.add(extension.id()))
                throw new IllegalArgumentException(
                    "Duplicate extension ID " + extension.id());
        for (var direction : facing.directions()) {
            var footprint = new java.util.HashSet<net.minecraft.core.BlockPos>();
            for (var extension : extensions)
                if (!footprint.add(extension.offset(direction)))
                    throw new IllegalArgumentException(
                        "Overlapping extensions facing " + direction + ": "
                            + extension.id());
        }
        if (rangeSlots.size() > 9
            || new java.util.HashSet<>(rangeSlots).size() != rangeSlots.size())
            throw new IllegalArgumentException(
                "Expected at most nine distinct range sockets");
        if (stackSize < 1 || stackSize > 64)
            throw new IllegalArgumentException("Stack size must be 1..64");
        if (portable && (processor == null
            || !zone.moddev.mc.lib.machine.feature.PortableProcessor.class
                .isAssignableFrom(processor.type())))
            throw new IllegalArgumentException(
                "Portable machines require a PortableProcessor");
        shapes = List.copyOf(shapes);
    }

    /**
     * Axis-aligned, block-local bounds, using the same 0..16 coordinates as
     * model boxes.
     */
    public record Shape(String id, String when, double x1, double y1, double z1,
        double x2, double y2, double z2) {
        public Shape {
            if (!(x1 >= 0 && y1 >= 0 && z1 >= 0 && x2 <= 16 && y2 <= 16
                && z2 <= 16 && x1 < x2 && y1 < y2 && z1 < z2))
                throw new IllegalArgumentException(
                    "Invalid machine shape: " + id);
        }
    }
}
