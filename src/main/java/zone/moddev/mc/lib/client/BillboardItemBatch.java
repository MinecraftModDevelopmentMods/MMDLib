package zone.moddev.mc.lib.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Render-thread cache for ordinary, unmodified item models. No stacks or world
 * references are retained.
 */
public final class BillboardItemBatch {
    private final float scale;
    private final int light;

    public BillboardItemBatch(float scale, int light) {
        if (!Float.isFinite(scale) || scale <= 0)
            throw new IllegalArgumentException(
                "Expected a positive item scale");
        this.scale = scale;
        this.light = light;
    }
    private final Map<Item, Mesh> cache = new LinkedHashMap<>(128, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Item, Mesh> eldest) {
            return size() > 128;
        }
    };
    private final Map<RenderType, List<Mesh>> batches = new IdentityHashMap<>();

    public void clear() {
        cache.clear();
        batches.clear();
    }

    /**
     * Capture the translated center only. If false, fall back to the normal
     * item renderer.
     */
    public boolean queue(Minecraft client, ItemStack stack,
        PoseStack.Pose pose) {
        if (!stack.getComponentsPatch().isEmpty() || stack.hasFoil()
            || stack.is(Items.TRIDENT) || stack.is(Items.SPYGLASS))
            return false;
        if (stack.getItem() instanceof BlockItem block
            && (block.getBlock() instanceof HalfTransparentBlock
                || block.getBlock() instanceof StainedGlassPaneBlock))
            return false;
        if (client.getItemColors().getColor(stack, 0) != -1)
            return false;
        var renderer = client.getItemRenderer();
        var model = renderer.getItemModelShaper().getItemModel(stack);
        if (model == null || model.getClass() != SimpleBakedModel.class
            || model.getOverrides() != ItemOverrides.EMPTY)
            return false;
        var mesh = cache.get(stack.getItem());
        // A resource reload replaces the baked model and its atlas coordinates.
        if (mesh == null || mesh.model != model) {
            var layers = model.getRenderTypes(stack, true);
            if (layers.size() != 1)
                return false;
            var layer = layers.getFirst();
            if (layer != Sheets.translucentCullBlockSheet()
                && layer != Sheets.cutoutBlockSheet()
                && layer != Sheets.solidBlockSheet())
                return false;
            var capture = new Capture();
            renderer.render(stack, ItemDisplayContext.FIXED, false,
                new PoseStack(), type -> {
                    if (type != layer)
                        capture.compatible = false;
                    return capture;
                }, light, OverlayTexture.NO_OVERLAY, model);
            if (!capture.compatible || capture.vertices.isEmpty()
                || capture.vertices.size() > 4096)
                return false;
            mesh = new Mesh(model, layer,
                capture.vertices.toArray(Vertex[]::new));
            cache.put(stack.getItem(), mesh);
        }
        if (mesh.used == 0)
            batches.computeIfAbsent(mesh.layer, ignored -> new ArrayList<>())
                .add(mesh);
        var matrix = pose.pose();
        mesh.place(matrix.m30(), matrix.m31(), matrix.m32());
        return true;
    }

    /**
     * Draw all queued centers with a shared rotation, using coordinates
     * relative to the render origin.
     */
    public void flush(PoseStack pose, Quaternionf camera,
        MultiBufferSource.BufferSource buffers) {
        if (batches.isEmpty())
            return;
        pose.pushPose();
        try {
            pose.mulPose(camera);
            pose.scale(scale, scale, scale);
            for (var entry : batches.entrySet()) {
                var meshes = entry.getValue();
                if (meshes.isEmpty())
                    continue;
                var out = buffers.getBuffer(entry.getKey());
                for (var mesh : meshes)
                    mesh.draw(pose.last(), out);
                buffers.endBatch(entry.getKey());
            }
        } finally {
            pose.popPose();
            for (var meshes : batches.values()) {
                for (var mesh : meshes)
                    mesh.used = 0;
                meshes.clear();
            }
        }
    }

    private static final class Mesh {
        final BakedModel model;
        final RenderType layer;
        final Vertex[] vertices;
        float[] centers = new float[12];
        int used;

        Mesh(BakedModel model, RenderType layer, Vertex[] vertices) {
            this.model = model;
            this.layer = layer;
            this.vertices = vertices;
        }

        void place(float x, float y, float z) {
            if (used == centers.length)
                centers = Arrays.copyOf(centers, used * 2);
            centers[used++] = x;
            centers[used++] = y;
            centers[used++] = z;
        }

        void draw(PoseStack.Pose pose, VertexConsumer out) {
            // All copies face the same camera. Rotate each local vertex once,
            // then only translate it.
            for (var v : vertices) {
                pose.pose().transformDirection(v.position, v.offset);
                pose.transformNormal(v.normal, v.direction);
            }
            for (int i = 0; i < used; i += 3) {
                float x = centers[i], y = centers[i + 1], z = centers[i + 2];
                for (var v : vertices) {
                    out.addVertex(x + v.offset.x, y + v.offset.y,
                        z + v.offset.z, v.color, v.u, v.v, v.overlay, v.light,
                        v.direction.x, v.direction.y, v.direction.z);
                }
            }
            used = 0;
        }
    }

    private static final class Vertex {
        final Vector3f position = new Vector3f(), normal = new Vector3f();
        final Vector3f offset = new Vector3f(), direction = new Vector3f();
        float u, v;
        int color, light, overlay;
    }

    /**
     * Let vanilla apply the FIXED transform, baked lighting and UVs when
     * populating the cache.
     */
    private static final class Capture implements VertexConsumer {
        final List<Vertex> vertices = new ArrayList<>();
        boolean compatible = true;
        Vertex vertex;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertex = new Vertex();
            vertex.position.set(x, y, z);
            vertices.add(vertex);
            return this;
        }
        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            vertex.color = a << 24 | r << 16 | g << 8 | b;
            return this;
        }
        @Override
        public VertexConsumer setUv(float u, float v) {
            vertex.u = u;
            vertex.v = v;
            return this;
        }
        @Override
        public VertexConsumer setUv1(int u, int v) {
            vertex.overlay = u | v << 16;
            return this;
        }
        @Override
        public VertexConsumer setUv2(int u, int v) {
            vertex.light = u | v << 16;
            return this;
        }
        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            vertex.normal.set(x, y, z);
            return this;
        }
    }
}
