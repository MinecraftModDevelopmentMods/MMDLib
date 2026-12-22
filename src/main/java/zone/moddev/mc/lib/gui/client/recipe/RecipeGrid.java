package zone.moddev.mc.lib.gui.client.recipe;

import java.io.InputStream;

import java.util.Objects;
import java.util.Optional;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import org.w3c.dom.Element;

/**
 * Client layout for machine recipes. Coordinates are local to the row, slot
 * coordinates refer to the 16px item.
 */
public record RecipeGrid(int width, int pitch, int top, int inputX,
    int inputColumns, int outputX, int outputColumns, int arrowX, int arrowY,
    int arrowWidth, int arrowHeight, ResourceLocation itemSlot,
    ResourceLocation fluidSlot, ResourceLocation arrow) {
    public static final RecipeGrid DEFAULT = new RecipeGrid(155, 20, 2, 2, 3,
        76, 4, 62, 4, 12, 12, ResourceLocation.parse("mmdlib:slot"),
        ResourceLocation.parse("mmdlib:slot"),
        ResourceLocation.parse("mmdlib:progress_arrow"));

    public RecipeGrid {
        Objects.requireNonNull(itemSlot);
        Objects.requireNonNull(fluidSlot);
        Objects.requireNonNull(arrow);
        if (width < 18 || width > 4096 || pitch < 18 || pitch > 4096 || top < 1
            || top > 4096 || inputX < 1 || outputX < 1 || inputColumns < 1
            || outputColumns < 1
            || inputX + (inputColumns - 1L) * pitch + 17 > width
            || outputX + (outputColumns - 1L) * pitch + 17 > width || arrowX < 0
            || arrowY < 0 || arrowWidth < 1 || arrowHeight < 1
            || (long) arrowX + arrowWidth > width
            || (long) arrowY + arrowHeight > top + pitch)
            throw new IllegalArgumentException(
                "Invalid recipe grid dimensions");
    }

    public int x(boolean output, int index) {
        return (output ? outputX : inputX)
            + index % (output ? outputColumns : inputColumns) * pitch;
    }
    public int y(boolean output, int index) {
        return top + index / (output ? outputColumns : inputColumns) * pitch;
    }

    /**
     * Read once per catalog projection. Absence preserves the existing JEI
     * category for other mods.
     */
    public static Optional<RecipeGrid> find(ResourceLocation type) {
        var path = type.withPath("recipe_layouts/" + type.getPath() + ".xml");
        var resource = Minecraft.getInstance().getResourceManager()
            .getResource(path);
        if (resource.isEmpty())
            return Optional.empty();
        try (var in = resource.get().open()) {
            return Optional.of(parse(in));
        } catch (Exception ex) {
            com.mojang.logging.LogUtils.getLogger()
                .warn("Invalid recipe layout {}, using default grid", path, ex);
            return Optional.of(DEFAULT);
        }
    }

    public static RecipeGrid parse(InputStream input) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature(
            "http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var root = factory.newDocumentBuilder().parse(input)
            .getDocumentElement();
        if (!root.getTagName().equals("recipe-grid")
            || root.getElementsByTagName("*").getLength() != 0)
            throw new IllegalArgumentException(
                "Expected a single recipe-grid element");
        var d = DEFAULT;
        return new RecipeGrid(number(root, "width", d.width),
            number(root, "pitch", d.pitch), number(root, "top", d.top),
            number(root, "input-x", d.inputX),
            number(root, "input-columns", d.inputColumns),
            number(root, "output-x", d.outputX),
            number(root, "output-columns", d.outputColumns),
            number(root, "arrow-x", d.arrowX),
            number(root, "arrow-y", d.arrowY),
            number(root, "arrow-width", d.arrowWidth),
            number(root, "arrow-height", d.arrowHeight),
            sprite(root, "item-slot", d.itemSlot),
            sprite(root, "fluid-slot", d.fluidSlot),
            sprite(root, "arrow", d.arrow));
    }

    private static int number(Element e, String name, int fallback) {
        return e.hasAttribute(name)
            ? Integer.parseInt(e.getAttribute(name))
            : fallback;
    }

    private static ResourceLocation sprite(Element e, String name,
        ResourceLocation fallback) {
        return e.hasAttribute(name)
            ? ResourceLocation.parse(e.getAttribute(name))
            : fallback;
    }
}
