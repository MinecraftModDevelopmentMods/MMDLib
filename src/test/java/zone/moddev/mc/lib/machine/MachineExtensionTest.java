package zone.moddev.mc.lib.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;

import net.neoforged.neoforge.capabilities.BlockCapability;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import zone.moddev.mc.lib.api.automation.ResourceGroup;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.api.capabilities.SideConfig;
import zone.moddev.mc.lib.common.loading.DefinitionLoader.SourceRoot;
import zone.moddev.mc.lib.machine.definition.MachineDefinition;
import zone.moddev.mc.lib.machine.definition.MachineDefinitions;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;
import zone.moddev.mc.lib.machine.neoforge.MachinePortAdapters;
import zone.moddev.mc.lib.machine.neoforge.MachineResourcePack;

class MachineExtensionTest {
    @TempDir
    Path directory;
    private MachineDefinition load(String children) throws Exception {
        return load(children, "");
    }

    private MachineDefinition load(String children, String controller)
        throws Exception {
        Files.createDirectories(directory.resolve("machine"));
        Files.writeString(directory.resolve("machine/stand.xml"),
            """
                <machine xmlns="https://moddev.zone/mmdlib/machine" version="1" extends="mmdlib:base_machine" name="Stand">
                  <appearance preset="model" model="test:block/base"/>
                  <extensions>%s</extensions>%s
                  <storage><items id="items"><slots id="exhibit" count="1" role="storage"/></items></storage>
                  <processor id="test" class="zone.moddev.mc.lib.machine.ItemDisplayTest$Fixture"/>
                  <screen xmlns="https://moddev.zone/mmdlib/screen"><fill name="machine"/><fill name="info"/></screen>
                </machine>
                """
                .formatted(children, controller));
        return MachineDefinitions
            .load(List.of(
                new SourceRoot("mmdlib", Path.of("src/main/resources/mmdlib"),
                    getClass().getClassLoader()),
                new SourceRoot("test", directory, getClass().getClassLoader())))
            .get(ResourceLocation.parse("test:stand"));
    }
    private static final String TOP = """
        <extension id="top" offset="1 1 0" collision="false" required-for-processing="true">
            <appearance model="test:block/top">
                <face-overlay id="lamp" face="front" texture="test:block/lamp" x="0" y="0" width="16" height="16" when="$processors.test.flag"/>
                <entity-display variable="$processors.test.occupant" item="false"/>
                <item-display mode="pedestal" slot="exhibit/0"/>
            </appearance>
            <shapes><shape bounds="3 0 3 13 8.5 13"/></shapes>
        </extension>
        """;
    @Test
    void portFixtureResolvesAllThreeResourceTypes() throws Exception {
        Files.createDirectories(directory.resolve("machine"));
        Files.copy(Path.of(
            "src/companionTest/resources/mmdlib/machine/test/access_points.xml"),
            directory.resolve("machine/access_points.xml"));
        var machine = MachineDefinitions
            .load(List.of(
                new SourceRoot("mmdlib", Path.of("src/main/resources/mmdlib"),
                    getClass().getClassLoader()),
                new SourceRoot("test", directory, getClass().getClassLoader())))
            .get(ResourceLocation.parse("test:access_points"));
        assertEquals(6, machine.behavior().automation().ports().size());
    }

    @Test
    void portsResolveGroupsAndRelativeFaces() throws Exception {
        String port = "<port group='exhibit' sides='top left' mode='input' when='$extensions.top.present'/>";
        String xml = TOP.replace("</extension>",
            "<automation>" + port + "</automation></extension>");
        var layout = load(xml, "<automation/>").behavior().automation();
        assertTrue(layout.explicitController());
        assertFalse(load(xml).behavior().automation().explicitController());
        var rule = layout.ports().getFirst();
        assertEquals("top", rule.endpoint());
        assertEquals(java.util.Set.of(RelativeFace.TOP, RelativeFace.LEFT),
            rule.sides());
        assertFalse(rule.unsided());
        for (var invalid : List.of(xml.replace(port, port + port),
            xml.replace("group='exhibit'", "group='missing'"),
            xml.replace("top left", "sideways"),
            xml.replace("top.present", "unknown.ready")))
            assertThrows(IllegalArgumentException.class, () -> load(invalid));
    }

    private interface Gas {
        boolean accepts(String sample);
    }

    @Test
    void customCapabilityGroupsObeyTheSamePortPolicy() throws Exception {
        var resource = ResourceType.register("test:port_gas", Gas.class);
        var cap = BlockCapability.createSided(resource.id(), Gas.class);
        var adapter = new MachinePortAdapters.Adapter<Gas>() {
            public ResourceType<Gas> type() {
                return resource;
            }
            public BlockCapability<Gas, Direction> capability() {
                return cap;
            }
            public List<ResourceGroup<Gas>> groups(
                MachineDefinition definition) {
                if (!definition.id()
                    .equals(ResourceLocation.parse("test:stand")))
                    return List.of();
                return List.of(new ResourceGroup<>("gas",
                    Component.literal("Gas"), 0xff0000, resource, IoMode.INPUT,
                    List.of(0), List.of(), new SideConfig(IoMode.INPUT)));
            }
            public Gas view(DefinedMachineEntity owner,
                ResourceGroup<Gas> group, Direction side, Supplier<IoMode> mode,
                Predicate<Object> filter) {
                return sample -> mode.get().canInsert() && filter.test(sample);
            }
            public Gas combine(List<Gas> views) {
                return sample -> views.stream()
                    .anyMatch(g -> g.accepts(sample));
            }
        };
        MachinePortAdapters.register(adapter);
        assertThrows(IllegalArgumentException.class,
            () -> MachinePortAdapters.register(adapter));
        var input = TOP.replace("</extension>",
            "<automation><port group='gas' sides='top' mode='input'/></automation></extension>");
        assertEquals("gas",
            load(input).behavior().automation().ports().getFirst().group());
        assertThrows(IllegalArgumentException.class,
            () -> load(input.replace("mode='input'", "mode='output'")));
    }

    @Test
    void ownedModelAndDisplay() throws Exception {
        var definition = load(TOP);
        var e = definition.behavior().extensions().getFirst();
        assertEquals(new BlockPos(0, 1, 1), e.offset(Direction.EAST));
        var edge = new BlockPos(-1, 40, -2);
        assertTrue(e.crossesChunk(edge, Direction.NORTH));
        assertFalse(e.crossesChunk(edge, Direction.EAST));
        assertTrue(e.crossesChunk(edge.south(), Direction.EAST));
        assertTrue(e.crossesChunk(BlockPos.ZERO, Direction.UP));
        assertEquals(new BlockPos(-1, 0, -1), e.offset(Direction.UP));
        assertEquals(0, e.appearance().itemDisplay().slot());
        assertEquals("occupant",
            e.appearance().entityDisplay().variable().name());
        assertTrue(e.requiredForProcessing());
        assertFalse(e.collision());
        assertEquals(8.5, e.appearance().shapes().getFirst().y2());
        var assets = MachineResourcePack.build(PackType.CLIENT_RESOURCES,
            Map.of(definition.id(), definition));
        assertTrue(assets.containsKey(
            ResourceLocation.parse("test:blockstates/stand_top.json")));
        assertFalse(assets.containsKey(
            ResourceLocation.parse("test:models/item/stand_top.json")));
    }
    @Test
    void activationUsesTypedControllerInputs() throws Exception {
        var xml = TOP.replace("offset=",
            "when='$processors.test.flag' offset=");
        var machine = load(xml);
        var condition = machine.behavior().extensions().getFirst()
            .activation(machine.visualDefaults());
        assertFalse(condition.test(machine.visualDefaults()));
        assertTrue(condition.test(Map.of("processors.test.flag", true)));
        for (var invalid : List.of("$extensions.ready",
            "$extensions.top.present", "$processors.test.unknown", "5", ""))
            assertThrows(IllegalArgumentException.class,
                () -> load(xml.replace("when='$processors.test.flag'",
                    "when='" + invalid + "'")));
    }

    @Test
    void exposesStatusToAppearances() throws Exception {
        var machine = load(TOP.replace("when=\"$processors.test.flag\"",
            "when=\"$extensions.top.blocked\""));
        var defaults = machine.visualDefaults();
        assertEquals("MISSING", defaults.get("extensions.top.status"));
        assertEquals(false, defaults.get("extensions.ready"));
        assertTrue(machine.visualConditions().stream()
            .anyMatch(c -> c.contains("$extensions.top.blocked")));
    }

    @Test
    void groupsShareRequestsAndKeepDistinctIdentities() throws Exception {
        var group = """
            <group id="mast" when="$processors.test.flag" atomic="true" required-for-processing="true">
              <extension id="shaft" offset="0 1 0"><appearance invisible="true"/></extension>
              <extension id="cap" offset="0 2 0"><appearance invisible="true"/></extension>
            </group>
            """;
        var parts = load(group).behavior().extensions();
        assertEquals(2, parts.size());
        for (var part : parts) {
            assertEquals("mast", part.atomicGroup());
            assertEquals("$processors.test.flag", part.when());
            assertTrue(part.requiredForProcessing());
        }
        assertThrows(IllegalArgumentException.class, () -> load(
            group.replace("id=\"cap\"", "id=\"cap\" when=\"true\"")));
        assertThrows(IllegalArgumentException.class,
            () -> load(group.replace("0 2 0", "0 1 0")));
        assertThrows(IllegalArgumentException.class,
            () -> load(group.replace("atomic=\"true\"", "storage=\"items\"")));
    }

    @Test
    void rejectAliasesOverlapsAndBadSources() {
        for (var invalid : List.of(TOP + TOP, TOP.replace("1 1 0", "0 0 0"),
            TOP.replace("exhibit/0", "exhibit/1"),
            TOP + "<extension id='other' offset='0 1 1' rotate='false'><appearance invisible='true'/></extension>",
            TOP.replace("id=\"top\"", "id=\"top\" block=\"test:stand\"")))
            assertThrows(IllegalArgumentException.class, () -> load(invalid));
    }
}
