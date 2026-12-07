package zone.moddev.mc.lib.gui.load;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.common.loading.DefinitionLoader.SourceRoot;
import zone.moddev.mc.lib.gui.load.ScreenReader.Node;

/**
 * Startup-compiled, common-side fragments shared by installed and held add-ons.
 */
public final class AddonEditors {
    private static volatile Map<ResourceLocation, Definition> installed = Map
        .of();

    public record Definition(FilterControl root,
        Map<String, FilterControl> controls) {
        public <T extends FilterControl> T control(String id, Class<T> type) {
            var result = controls.get(id);
            if (!type.isInstance(result))
                throw new IllegalArgumentException(
                    "Expected " + type.getSimpleName() + " control " + id);
            return type.cast(result);
        }
    }

    private final Map<ResourceLocation, Node> files;
    private final Map<ResourceLocation, Definition> compiled = new HashMap<>();
    private final Set<ResourceLocation> resolving = new LinkedHashSet<>();

    private AddonEditors(Map<ResourceLocation, Node> files) {
        this.files = files;
    }

    public static Definition require(ResourceLocation id) {
        var editor = installed.get(id);
        if (editor == null)
            throw new IllegalArgumentException("Unknown add-on editor " + id);
        return editor;
    }

    public static void install(List<SourceRoot> roots) {
        installed = load(roots);
    }

    /**
     * Standalone loader for validation tools. Does not modify the live
     * registry.
     */
    public static Map<ResourceLocation, Definition> load(
        List<SourceRoot> roots) {
        var nodes = ScreenLoader.discover(roots, "addon_editor", schema())
            .nodes();
        var loader = new AddonEditors(nodes);
        nodes.forEach((id, node) -> loader.compile(id, node));
        return Map.copyOf(loader.compiled);
    }

    private Definition compile(ResourceLocation id, Node reference) {
        var cached = compiled.get(id);
        if (cached != null)
            return cached;
        var node = files.get(id);
        if (node == null)
            throw error(reference, "Missing add-on editor " + id);
        if (!resolving.add(id))
            throw error(reference,
                "Cyclic editor include " + resolving + " -> " + id);
        if (resolving.size() > 32)
            throw error(reference, "Too many nested editor includes");
        try {
            var root = read(node, 0);
            var controls = new HashMap<String, FilterControl>();
            for (var element : FilterControl.flatten(root))
                controls.put(element.id(), element);
            var definition = new Definition(root, Map.copyOf(controls));
            compiled.put(id, definition);
            return definition;
        } catch (ScreenException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw error(node, e.getMessage());
        } finally {
            resolving.remove(id);
        }
    }

    private FilterControl read(Node node, int depth) {
        if (depth > 8)
            throw error(node, "Editor nesting exceeds eight levels");
        var a = node.attributes();
        var id = a.get("id");
        try {
            return switch (node.name()) {
                case "include" ->
                    compile(ResourceLocation.parse(a.get("ref")), node).root();
                case "row",
                    "column" -> new FilterControl.Box(id,
                        node.name().equals("row"), node.children().stream()
                            .map(child -> read(child, depth + 1)).toList());
                case "samples" -> new FilterControl.Samples(id,
                    Integer.parseInt(a.get("count")), ResourceType
                        .require(ResourceLocation.parse(a.get("resource"))));
                case "dye-palette" -> new FilterControl.DyePalette(id);
                case "toggle" -> new FilterControl.Toggle(id,
                    ResourceLocation.parse(a.get("icon")),
                    ResourceLocation.parse(a.get("selected-icon")),
                    Component.translatable(a.get("label")),
                    Component.translatable(a.get("selected-label")),
                    Integer.parseInt(a.get("width")),
                    Integer.parseInt(a.get("height")));
                default ->
                    throw error(node, "Unknown editor element " + node.name());
            };
        } catch (ScreenException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ScreenException(node.source(), node.line(),
                e.getMessage(), e);
        }
    }

    private static ScreenException error(Node node, String message) {
        return new ScreenException(node.source(), node.line(), message);
    }

    private static Schema schema() {
        try (var stream = AddonEditors.class
            .getResourceAsStream("/mmdlib/schema/addon_editor.xsd")) {
            if (stream == null)
                throw new IllegalStateException("Missing add-on editor schema");
            var factory = SchemaFactory
                .newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newSchema(new StreamSource(stream));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load add-on editor schema",
                failure);
        }
    }
}
