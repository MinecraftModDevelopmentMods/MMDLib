package zone.moddev.mc.lib.machine.neoforge.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

import zone.moddev.mc.lib.api.entity.EntityPreviewCache;
import zone.moddev.mc.lib.api.entity.EntitySnapshot;
import zone.moddev.mc.lib.api.entity.EntitySnapshotPolicy;
import zone.moddev.mc.lib.gui.client.EntityDisplayRendering;
import zone.moddev.mc.lib.gui.client.EntityPreviewPolicies;
import zone.moddev.mc.lib.machine.definition.EntityDisplay;
import zone.moddev.mc.lib.machine.definition.MachineDefinition;
import zone.moddev.mc.lib.machine.definition.MachineExtension;
import zone.moddev.mc.lib.machine.feature.PortableVariable;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;
import zone.moddev.mc.lib.machine.neoforge.MachineContent;

/**
 * Automatic registration for XML block/item entity displays, including resource
 * reloads.
 */
@EventBusSubscriber(modid = "mmdlib", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class MachineEntityDisplays {
    private static final List<java.lang.ref.WeakReference<EntityPreviewCache<?>>> CACHES = new ArrayList<>();

    private record Binding(EntityDisplay display,
        PortableVariable<?>.Reader reader,
        Optional<EntitySnapshotPolicy<?>> policy) {
        static Binding of(MachineDefinition definition) {
            return of(definition, definition.behavior().entityDisplay());
        }

        static Binding of(MachineDefinition definition, EntityDisplay display) {
            var processor = definition.processorSchemas()
                .get(display.variable().processor());
            var reference = processor
                .portableVariable(display.variable().name()).orElse(null);
            return new Binding(display,
                reference == null ? null : reference.reader(64),
                reference == null
                    ? Optional.empty()
                    : reference.entityPolicy());
        }

        EntitySnapshot read(ItemStack stack) {
            return reader != null
                && reader.read(stack) instanceof EntitySnapshot snapshot
                    ? snapshot
                    : EntitySnapshot.EMPTY;
        }

        EntityPreviewCache<LivingEntity> cache() {
            var cache = new EntityPreviewCache<LivingEntity>(64,
                (snapshot, level) -> EntityPreviewPolicies.create(snapshot,
                    level, policy));
            CACHES.add(new java.lang.ref.WeakReference<>(cache));
            return cache;
        }
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(
            () -> MachineContent.definitions().values().forEach(definition -> {
                var display = definition.behavior().entityDisplay();
                if (display != null && display.itemProperty() != null) {
                    var binding = Binding.of(definition);
                    ItemProperties.register(
                        MachineContent.item(definition.id()),
                        display.itemProperty(), (stack, level, entity,
                            seed) -> binding.read(stack).isEmpty() ? 0 : 1);
                }
            }));
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        for (var definition : MachineContent.definitions().values()) {
            var behavior = definition.behavior();
            var layers = new ArrayList<Layer>();
            addLayer(layers, definition, null, behavior.entityDisplay(),
                behavior.itemDisplay());
            for (var extension : behavior.extensions()) {
                var view = extension.appearance();
                addLayer(layers, definition, extension, view.entityDisplay(),
                    view.itemDisplay());
            }
            if (!layers.isEmpty())
                event.registerBlockEntityRenderer(
                    MachineContent.entityType(definition.id()),
                    context -> new BlockEntityRenderer<DefinedMachineEntity>() {
                        @Override
                        public boolean shouldRenderOffScreen(
                            DefinedMachineEntity machine) {
                            // Section compilation normally assigns every
                            // display
                            // to the controller's section alone.
                            for (var layer : layers)
                                if (outsideSection(machine.getBlockPos(),
                                    layer.origin(machine)))
                                    return true;
                            return false;
                        }

                        @Override
                        public boolean shouldRender(
                            DefinedMachineEntity machine, Vec3 camera) {
                            for (var layer : layers)
                                if (inRange(layer.origin(machine), camera,
                                    getViewDistance()))
                                    return true;
                            return false;
                        }

                        @Override
                        public AABB getRenderBoundingBox(
                            DefinedMachineEntity machine) {
                            var bounds = new AABB(machine.getBlockPos());
                            for (var layer : layers)
                                bounds = bounds.minmax(
                                    new AABB(layer.origin(machine)).inflate(2));
                            return bounds;
                        }
                        @Override
                        public void render(DefinedMachineEntity machine,
                            float partial, PoseStack pose,
                            MultiBufferSource buffers, int light, int overlay) {
                            var camera = context
                                .getBlockEntityRenderDispatcher().camera;
                            for (var layer : layers)
                                if (camera == null || inRange(
                                    layer.origin(machine), camera.getPosition(),
                                    getViewDistance()))
                                    layer.draw(machine, partial, pose, buffers,
                                        light, overlay);
                        }
                    });
        }
    }

    static boolean outsideSection(BlockPos controller, BlockPos display) {
        return SectionPos.asLong(controller) != SectionPos.asLong(display);
    }

    static boolean inRange(BlockPos display, Vec3 camera, int distance) {
        return Vec3.atCenterOf(display).closerThan(camera, distance);
    }

    private static void addLayer(List<Layer> layers,
        MachineDefinition definition, MachineExtension extension,
        EntityDisplay entity,
        zone.moddev.mc.lib.machine.definition.ItemDisplay item) {
        if (entity != null && entity.block() || item != null)
            layers.add(new Layer(extension,
                entity != null && entity.block()
                    ? new BlockDisplay(Binding.of(definition, entity))
                    : null,
                item == null ? null : new MachineItemDisplay(item)));
    }

    private record Layer(MachineExtension extension, BlockDisplay entity,
        MachineItemDisplay item) {
        BlockPos origin(DefinedMachineEntity machine) {
            return extension == null
                ? machine.getBlockPos()
                : machine.getBlockPos()
                    .offset(extension.offset(machine.facing()));
        }
        void draw(DefinedMachineEntity machine, float partial, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
            var origin = origin(machine);
            var facing = machine.facing();
            pose.pushPose();
            try {
                if (extension != null) {
                    if (!machine.hasExtension(extension.id()))
                        return;
                    facing = extension.facing(facing);
                    var delta = origin.subtract(machine.getBlockPos());
                    pose.translate(delta.getX(), delta.getY(), delta.getZ());
                    light = LevelRenderer.getLightColor(machine.getLevel(),
                        origin);
                }
                if (entity != null)
                    entity.renderAt(machine, partial, pose, buffers, light,
                        overlay, origin, facing);
                if (item != null)
                    item.renderAt(machine, partial, pose, buffers, light,
                        overlay, origin, facing);
            } finally {
                pose.popPose();
            }
        }
    }

    @SubscribeEvent
    public static void items(RegisterClientExtensionsEvent event) {
        for (var definition : MachineContent.definitions().values())
            if (definition.behavior().entityDisplay() != null
                && definition.behavior().entityDisplay().item()) {
                var binding = Binding.of(definition);
                event.registerItem(new IClientItemExtensions() {
                    private ItemDisplay renderer;

                    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                        if (renderer == null)
                            renderer = new ItemDisplay(binding);
                        return renderer;
                    }
                }, MachineContent.item(definition.id()));
            }
    }

    @SubscribeEvent
    public static void models(ModelEvent.ModifyBakingResult event) {
        // Baking runs on a worker; cache registration, reads and invalidation
        // must all remain on the client/render thread.
        Minecraft.getInstance().execute(MachineEntityDisplays::clear);
        for (var definition : MachineContent.definitions().values())
            if (definition.behavior().entityDisplay() != null
                && definition.behavior().entityDisplay().item())
                event.getModels().computeIfPresent(
                    ModelResourceLocation.inventory(definition.id()),
                    (id, model) -> new EntityDisplayItemModel(model));
    }

    private static void clear() {
        CACHES.removeIf(reference -> {
            var cache = reference.get();
            if (cache == null)
                return true;
            cache.clear();
            return false;
        });
    }

    @EventBusSubscriber(modid = "mmdlib", value = Dist.CLIENT)
    public static final class WorldLifecycle {
        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            clear();
        }
    }

    private static final class BlockDisplay {
        private final Binding binding;
        private final EntityPreviewCache<LivingEntity> cache;

        BlockDisplay(Binding binding) {
            this.binding = binding;
            cache = binding.cache();
        }

        void renderAt(DefinedMachineEntity machine, float partialTick,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay,
            BlockPos origin, Direction facing) {
            var display = binding.display();
            if (!(display.variable()
                .read(machine) instanceof EntitySnapshot snapshot))
                return;
            var entity = cache.get(machine.getLevel(), snapshot);
            if (entity == null)
                return;
            var offset = display.offset(facing);
            entity.setPos(origin.getX() + offset.x, origin.getY() + offset.y,
                origin.getZ() + offset.z);
            pose.pushPose();
            try {
                pose.translate(offset.x, offset.y, offset.z);
                if (facing.getAxis().isVertical()) {
                    pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(
                        facing == net.minecraft.core.Direction.UP ? 180 : 0));
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(
                        facing == net.minecraft.core.Direction.UP ? 90 : -90));
                }
                EntityDisplayRendering.render(entity, pose, buffers, light,
                    partialTick, display.width(), display.height(),
                    (facing.getAxis().isVertical() ? 180 : facing.toYRot())
                        + display.yaw());
            } finally {
                pose.popPose();
            }
        }
    }

    private static final class ItemDisplay
        extends
            BlockEntityWithoutLevelRenderer {
        private final Binding binding;
        private final EntityPreviewCache<LivingEntity> cache;

        ItemDisplay(Binding binding) {
            super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
            this.binding = binding;
            cache = binding.cache();
        }

        public void renderByItem(ItemStack stack, ItemDisplayContext context,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            var minecraft = Minecraft.getInstance();
            var items = minecraft.getItemRenderer();
            var model = items.getModel(stack, minecraft.level, null, 0);
            if (model instanceof EntityDisplayItemModel wrapped)
                model = wrapped.geometry();
            for (var pass : model.getRenderPasses(stack, true))
                for (var type : pass.getRenderTypes(stack, true))
                    items.renderModelLists(pass, stack, light, overlay, pose,
                        ItemRenderer.getFoilBufferDirect(buffers, type, true,
                            stack.hasFoil()));
            var entity = cache.get(minecraft.level, binding.read(stack));
            if (entity == null)
                return;
            var display = binding.display();
            pose.pushPose();
            try {
                pose.translate(display.x(), display.y(), display.z());
                EntityDisplayRendering.render(entity, pose, buffers, light,
                    minecraft.getTimer().getGameTimeDeltaPartialTick(false),
                    display.width(), display.height(), display.itemYaw());
            } finally {
                pose.popPose();
            }
        }
    }
}
