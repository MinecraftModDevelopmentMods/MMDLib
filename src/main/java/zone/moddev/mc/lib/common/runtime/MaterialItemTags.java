package zone.moddev.mc.lib.common.runtime;

import java.nio.charset.StandardCharsets;

import java.util.Collection;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import zone.moddev.mc.lib.common.factories.MaterialFactory;

/**
 * The tags every material part gets: tool, armor and enchantability tags,
 * {@code minecraft:arrows} and {@code c:arrows}, the {@code c:tools/*} tags,
 * {@code c:<form>/<material>} for ingots, gems, dusts, nuggets, rods, gears and
 * raw materials, and for block parts both block and item tags:
 * {@code c:<form>/<material>} for storage blocks, raw blocks, ores, bars and
 * plates, the ore's {@code c:ores_in_ground/*}, the block's own template tags,
 * and their vanilla item twins. Only materials registered through MMDLib are
 * tagged, under the material's registered name (the path of its ID), never a
 * name inferred from content IDs. MMDLib adds them for every loaded material,
 * whatever its source, through {@link MaterialTagPack}.
 */
public final class MaterialItemTags {
    private static final Set<String> ARMOR = Set.of("helmet", "chestplate",
        "leggings", "boots");
    private static final Set<String> DURABLE = Set.of("bow", "crossbow",
        "fishing_rod", "shears", "shield", "axe", "pickaxe", "shovel", "hoe",
        "sword", "crackhammer", "scythe", "helmet", "chestplate", "leggings",
        "boots");
    private static final Set<String> MINING = Set.of("axe", "pickaxe", "shovel",
        "hoe", "crackhammer", "scythe");
    private static final Set<String> WEAPON = Set.of("sword", "axe", "scythe",
        "crackhammer");
    private static final Set<String> VANILLA_TOOL = Set.of("pickaxe", "axe",
        "shovel", "hoe", "sword");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .create();
    /** Block tags vanilla also has as item tags, for block items. */
    private static final Set<String> VANILLA_ITEM_TWINS = Set.of(
        "minecraft:anvil", "minecraft:buttons", "minecraft:doors",
        "minecraft:fence_gates", "minecraft:fences", "minecraft:slabs",
        "minecraft:stairs", "minecraft:trapdoors", "minecraft:walls");

    /** The registry a tag belongs to. */
    public enum Registry {
        BLOCK("block"), ITEM("item");

        private final String folder;

        Registry(String folder) {
            this.folder = folder;
        }
    }

    /** Receives a tag's registry, its ID and the entry to add. */
    @FunctionalInterface
    public interface TagSink {
        void accept(Registry registry, String tag, String entry);
    }

    private MaterialItemTags() {
    }

    /**
     * Passes each tag an item of {@code part} belongs to, with the entry to add
     * (the item ID, or a {@code #tag} for the parent common tags).
     *
     * @param part the part's short ID, such as {@code sword} ({@code mmdlib}
     *            parts) or a full ID for other mods' parts, which get no tags
     * @param material the material's name, the path of its ID
     * @param item the item's registry ID
     * @param tag receives the tag ID and the entry
     */
    public static void forPart(String part, String material, String item,
        BiConsumer<String, String> tag) {
        switch (part) {
            case "bow" -> tag.accept("minecraft:enchantable/bow", item);
            case "crossbow" ->
                tag.accept("minecraft:enchantable/crossbow", item);
            case "fishing_rod" ->
                tag.accept("minecraft:enchantable/fishing", item);
            default -> {
            }
        }
        if (DURABLE.contains(part))
            tag.accept("minecraft:enchantable/durability", item);
        if (MINING.contains(part)) {
            tag.accept("minecraft:enchantable/mining", item);
            tag.accept("minecraft:enchantable/mining_loot", item);
        }
        if (WEAPON.contains(part)) {
            tag.accept("minecraft:enchantable/weapon", item);
            tag.accept("minecraft:enchantable/sharp_weapon", item);
        }
        if (part.equals("sword"))
            tag.accept("minecraft:enchantable/sword", item);
        var tool = switch (part) {
            case "bow", "crossbow", "fishing_rod", "shield" -> part;
            case "shears" -> "shear";
            case "crackhammer" -> "mining_tool";
            case "scythe" -> "melee_weapon";
            default -> null;
        };
        if (tool != null)
            tag.accept("c:tools/" + tool, item);
        if (part.equals("arrow") || part.equals("bolt")) {
            tag.accept("minecraft:arrows", item);
            tag.accept("c:arrows", item);
        }
        if (VANILLA_TOOL.contains(part))
            tag.accept("minecraft:" + part + "s", item);
        if (ARMOR.contains(part)) {
            var slot = switch (part) {
                case "helmet" -> "head_armor";
                case "chestplate" -> "chest_armor";
                case "leggings" -> "leg_armor";
                default -> "foot_armor";
            };
            tag.accept("minecraft:enchantable/armor", item);
            tag.accept("minecraft:enchantable/" + slot, item);
            tag.accept("minecraft:" + slot, item);
        }
        var common = switch (part) {
            case "dust" -> "dusts";
            case "ingot" -> "ingots";
            case "gem" -> "gems";
            case "nugget" -> "nuggets";
            case "rod" -> "rods";
            case "gear" -> "gears";
            case "raw" -> "raw_materials";
            default -> null;
        };
        if (common != null)
            common(common + "/" + material, item, tag);
    }

    /**
     * Passes each tag a block of {@code part} belongs to. The common tags go to
     * both registries; the template's own tags (which include the material's
     * harvest tags) go to blocks, and those vanilla also keeps for items go to
     * items too.
     *
     * @param part the part's short ID, such as {@code bars}
     * @param material the material's name, the path of its ID
     * @param block the block's registry ID, also its item's
     * @param templateTags the block's own tags
     * @param hasItem whether the block has an item to tag
     * @param tag receives the registry, the tag ID and the entry
     */
    public static void forBlockPart(String part, String material, String block,
        Collection<String> templateTags, boolean hasItem, TagSink tag) {
        BiConsumer<String, String> both = (id, entry) -> {
            tag.accept(Registry.BLOCK, id, entry);
            if (hasItem)
                tag.accept(Registry.ITEM, id, entry);
        };
        for (var id : templateTags) {
            tag.accept(Registry.BLOCK, id, block);
            if (hasItem && VANILLA_ITEM_TWINS.contains(id))
                tag.accept(Registry.ITEM, id, block);
        }
        var form = blockForm(part, material);
        if (form != null)
            common(form, block, both);
        var ground = switch (part) {
            case "ore" -> "stone";
            case "netherore" -> "netherrack";
            case "endore" -> "end_stone";
            default -> null;
        };
        if (ground != null)
            both.accept("c:ores_in_ground/" + ground, block);
    }

    /** The {@code c:} form a block part fills, such as {@code bars/tin}. */
    private static String blockForm(String part, String material) {
        return switch (part) {
            case "block" -> "storage_blocks/" + material;
            case "raw_block" -> "storage_blocks/raw_" + material;
            case "bars" -> "bars/" + material;
            case "plate" -> "plates/" + material;
            case "ore", "netherore", "endore" -> "ores/" + material;
            default -> null;
        };
    }

    /**
     * Adds {@code entry} to {@code c:<form>} (such as {@code ingots/tin}) and
     * that tag to its parent ({@code c:ingots}).
     */
    private static void common(String form, String entry,
        BiConsumer<String, String> tag) {
        tag.accept("c:" + form, entry);
        var parent = form.substring(0, form.indexOf('/'));
        tag.accept("c:" + parent, "#c:" + form);
    }

    /**
     * The tag files for {@code materials}, by pack path, such as
     * {@code data/minecraft/tags/item/swords.json}. Each adds to its tag
     * ({@code replace} is false) and lists each entry once, as optional, so
     * content a mod loaded but did not register cannot break the tag.
     */
    public static SortedMap<String, byte[]> data(
        Collection<MaterialFactory.Result> materials) {
        var tags = new TreeMap<String, TreeSet<String>>();
        TagSink sink = (registry, tag, entry) -> {
            var separator = tag.indexOf(':');
            tags.computeIfAbsent("data/" + tag.substring(0, separator)
                + "/tags/" + registry.folder + "/"
                + tag.substring(separator + 1) + ".json",
                key -> new TreeSet<>()).add(entry);
        };
        for (var result : materials)
            collect(result, sink);
        var files = new TreeMap<String, byte[]>();
        tags.forEach((path, entries) -> files.put(path, json(entries)));
        return files;
    }

    private static void collect(MaterialFactory.Result result, TagSink sink) {
        var name = result.material().name().orElseThrow().getPath();
        var plan = result.content();
        plan.items().forEach((part, item) -> {
            if (!plan.blocks().containsKey(part))
                forPart(part.id(), name, item.name().toString(),
                    (tag, entry) -> sink.accept(Registry.ITEM, tag, entry));
        });
        plan.blocks()
            .forEach((part, block) -> forBlockPart(part.id(), name,
                block.name().toString(),
                block.tags().stream().map(Object::toString).toList(),
                plan.items().containsKey(part), sink));
    }

    private static byte[] json(Collection<String> entries) {
        var body = new JsonObject();
        body.addProperty("replace", false);
        var values = new JsonArray();
        for (var entry : entries) {
            var value = new JsonObject();
            value.addProperty("id", entry);
            value.addProperty("required", false);
            values.add(value);
        }
        body.add("values", values);
        return GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
    }
}
