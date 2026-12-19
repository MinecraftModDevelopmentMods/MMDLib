package zone.moddev.mc.lib.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;

import java.nio.file.Files;
import java.nio.file.Path;

import java.util.List;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import zone.moddev.mc.lib.api.automation.FilterControl;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.common.loading.DefinitionLoader.SourceRoot;
import zone.moddev.mc.lib.gui.layout.FilterPanelLayout;
import zone.moddev.mc.lib.gui.load.AddonEditors;
import zone.moddev.mc.lib.gui.load.ScreenException;

class AddonEditorsTest {
    @TempDir
    Path root;

    private List<SourceRoot> sources(String content) throws IOException {
        var path = Files.createDirectories(root.resolve("addon_editor"))
            .resolve("tier.xml");
        Files.writeString(path,
            "<column xmlns=\"https://moddev.zone/mmdlib/addon-editor\" id=\"tier\">"
                + content + "</column>");
        var loader = getClass().getClassLoader();
        return List.of(new SourceRoot("example", root, loader), new SourceRoot(
            "mmdlib", Path.of("src/main/resources/mmdlib"), loader));
    }

    @Test
    void nestedPaletteWrapsWithinItsColumn() throws IOException {
        var tier = AddonEditors.load(sources("""
            <row id="settings">
              <column id="colour"><dye-palette id="channel"/></column>
              <samples id="samples" resource="mmdlib:items" count="3"/>
            </row>
            """)).get(ResourceLocation.parse("example:tier"));
        var panel = FilterPanelLayout.of(tier.root(), 158);
        var palette = panel.controls().get("channel");
        assertEquals(77, palette.width());
        assertEquals(4, FilterControl.DyePalette.columns(palette.width()));
        assertEquals(72, palette.height());
        assertEquals(palette.bottom(), panel.height());
        assertEquals(palette.right() + 2, panel.controls().get("samples").x());
    }

    @Test
    void composedEditorReusesControlsAndLayout() throws IOException {
        var editors = AddonEditors.load(sources("""
            <include ref="mmdlib:basic_item_filter"/>
            <dye-palette id="channel"/>
            """));
        var item = editors
            .get(ResourceLocation.parse("mmdlib:basic_item_filter"));
        var fluid = editors
            .get(ResourceLocation.parse("mmdlib:basic_fluid_filter"));
        var tier = editors.get(ResourceLocation.parse("example:tier"));
        assertSame(item.root(), tier.root().children().getFirst());
        assertSame(item.controls().get("deny"), fluid.controls().get("deny"));
        assertEquals(3,
            tier.control("samples", FilterControl.Samples.class).count());
        assertEquals(1,
            fluid.control("samples", FilterControl.Samples.class).count());
        assertSame(ResourceType.FLUIDS,
            fluid.control("samples", FilterControl.Samples.class).resource());
        var panel = FilterPanelLayout.of(tier.root(), 158);
        var toggle = panel.controls().get("deny");
        var slot = tier.control("samples", FilterControl.Samples.class)
            .sampleBounds(panel.controls().get("samples"), 0);
        assertEquals(slot.width(), toggle.width());
        assertEquals(slot.y(), toggle.y());
        assertEquals(slot.bottom(), toggle.bottom());
        assertEquals(20, panel.controls().get("channel").y());
        assertEquals(56, panel.height());
    }

    @Test
    void invalidEditsNameTheFile() throws IOException {
        for (var xml : List.of("<include ref=\"example:tier\"/>",
            "<include ref=\"absent:editor\"/>",
            "<include ref=\"mmdlib:basic_item_filter\"/><dye-palette id=\"deny\"/>",
            "<samples id=\"bad\" resource=\"mmdlib:items\" count=\"0\"/>",
            "<dye-palette id=\"channel\" unexpected=\"true\"/>")) {
            var files = sources(xml);
            var error = assertThrows(ScreenException.class,
                () -> AddonEditors.load(files));
            assertTrue(error.getMessage().contains("tier.xml:"),
                error.getMessage());
        }
    }
}
