package zone.moddev.mc.lib.common.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.MaterialExtensions;
import zone.moddev.mc.lib.common.builders.MaterialBuilder;
import zone.moddev.mc.lib.common.factories.MaterialFactory;

class MaterialItemTagsTest {
    private static MaterialFactory.Result material(String id) {
        return new MaterialFactory(MaterialExtensions.GLOBAL, mod -> true)
            .create(
                MaterialBuilder.create().setName(id).setHardness(8).build());
    }

    private static JsonObject tag(Map<String, byte[]> files, String path) {
        var bytes = files.get(path);
        assertTrue(bytes != null, "missing " + path);
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8))
            .getAsJsonObject();
    }

    private static List<String> ids(JsonObject tag) {
        var ids = new ArrayList<String>();
        tag.getAsJsonArray("values").forEach(value -> {
            var entry = value.getAsJsonObject();
            assertFalse(entry.get("required").getAsBoolean(),
                "entries are optional");
            ids.add(entry.get("id").getAsString());
        });
        return ids;
    }

    @Test
    void tagsEveryMaterialsItemsByPart() {
        var files = MaterialItemTags.data(
            List.of(material("alpha:orichalcum"), material("beta:mithril")));
        var swords = tag(files, "data/minecraft/tags/item/swords.json");
        assertFalse(swords.get("replace").getAsBoolean(), "adds to the tag");
        assertEquals(List.of("alpha:orichalcum_sword", "beta:mithril_sword"),
            ids(swords));
        assertTrue(
            ids(tag(files, "data/minecraft/tags/item/enchantable/sword.json"))
                .contains("beta:mithril_sword"));
        assertTrue(ids(
            tag(files, "data/minecraft/tags/item/enchantable/foot_armor.json"))
            .contains("alpha:orichalcum_boots"));
        assertTrue(
            ids(tag(files, "data/minecraft/tags/item/enchantable/mining.json"))
                .containsAll(List.of("alpha:orichalcum_pickaxe",
                    "alpha:orichalcum_crackhammer",
                    "alpha:orichalcum_scythe")));
        assertTrue(ids(tag(files, "data/c/tags/item/arrows.json")).containsAll(
            List.of("alpha:orichalcum_arrow", "alpha:orichalcum_bolt")));
        assertEquals(List.of("alpha:orichalcum_ingot"),
            ids(tag(files, "data/c/tags/item/ingots/orichalcum.json")));
        assertTrue(ids(tag(files, "data/c/tags/item/ingots.json"))
            .contains("#c:ingots/orichalcum"));
    }

    @Test
    void listsEachEntryOnce() {
        var files = MaterialItemTags.data(List.of(material("alpha:orichalcum"),
            material("alpha:orichalcum")));
        assertEquals(List.of("alpha:orichalcum_sword"),
            ids(tag(files, "data/minecraft/tags/item/swords.json")));
    }

    @Test
    void tagsBlockPartsAsBlocksAndItems() {
        var files = MaterialItemTags
            .data(List.of(material("alpha:orichalcum")));
        for (var registry : List.of("block", "item")) {
            var root = "data/c/tags/" + registry + "/";
            assertEquals(List.of("alpha:orichalcum_bars"),
                ids(tag(files, root + "bars/orichalcum.json")));
            assertEquals(List.of("#c:bars/orichalcum"),
                ids(tag(files, root + "bars.json")));
            assertEquals(List.of("alpha:orichalcum_block"),
                ids(tag(files, root + "storage_blocks/orichalcum.json")));
            assertTrue(ids(tag(files, root + "plates.json"))
                .contains("#c:plates/orichalcum"));
            assertTrue(ids(tag(files, root + "ores.json"))
                .contains("#c:ores/orichalcum"));
            assertTrue(ids(tag(files, root + "ores_in_ground/netherrack.json"))
                .contains("alpha:orichalcum_netherore"));
            assertTrue(ids(
                tag(files, "data/minecraft/tags/" + registry + "/slabs.json"))
                .contains("alpha:orichalcum_slab"));
        }
        assertTrue(ids(tag(files, "data/minecraft/tags/block/climbable.json"))
            .contains("alpha:orichalcum_ladder"));
        assertFalse(
            files.containsKey("data/minecraft/tags/item/climbable.json"),
            "block-only tags stay off items");
    }

    @Test
    void barsAreTaggedByMaterialName() {
        var files = MaterialItemTags.data(List.of(material("basemetals:steel"),
            material("othermod:aluminum")));
        for (var registry : List.of("block", "item")) {
            var root = "data/c/tags/" + registry + "/";
            assertEquals(List.of("basemetals:steel_bars"),
                ids(tag(files, root + "bars/steel.json")));
            assertEquals(List.of("othermod:aluminum_bars"),
                ids(tag(files, root + "bars/aluminum.json")));
            assertEquals(List.of("#c:bars/aluminum", "#c:bars/steel"),
                ids(tag(files, root + "bars.json")));
        }
    }

    @Test
    void tagsNothingWithoutMaterials() {
        assertTrue(MaterialItemTags.data(List.of()).isEmpty(),
            "vanilla content is left to its own tags");
    }

    @Test
    void tagsToolsArmorAndGems() {
        var files = MaterialItemTags
            .data(List.of(material("alpha:orichalcum")));
        assertTrue(ids(tag(files, "data/c/tags/item/tools/shear.json"))
            .contains("alpha:orichalcum_shears"));
        assertTrue(ids(tag(files, "data/c/tags/item/tools/mining_tool.json"))
            .contains("alpha:orichalcum_crackhammer"));
        assertTrue(ids(tag(files, "data/minecraft/tags/item/head_armor.json"))
            .contains("alpha:orichalcum_helmet"));
        assertTrue(ids(tag(files, "data/c/tags/item/gems.json"))
            .contains("#c:gems/orichalcum"));
    }
}
