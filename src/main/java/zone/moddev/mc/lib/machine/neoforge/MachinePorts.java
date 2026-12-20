package zone.moddev.mc.lib.machine.neoforge;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.NeighborUpdater;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.EventHooks;

import zone.moddev.mc.lib.api.automation.AutomationInventory;
import zone.moddev.mc.lib.api.automation.ResourceGroup;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.api.capabilities.SideConfig;
import zone.moddev.mc.lib.machine.definition.AutomationPorts.Port;
import zone.moddev.mc.lib.machine.definition.AutomationPorts;
import zone.moddev.mc.lib.machine.definition.MachineDefinition;
import zone.moddev.mc.lib.machine.definition.MachineExtension;
import zone.moddev.mc.lib.machine.presentation.VisualCondition;
import zone.moddev.mc.lib.machine.presentation.VisualVariables;

/** Maps a physical access point to the owning controller's named resources. */
public final class MachinePorts {
    private final DefinedMachineEntity host;
    private final Map<String, Port> rules = new LinkedHashMap<>();
    private final Map<String, MachineExtension> extensions = new LinkedHashMap<>();
    private AutomationInventory inventory;
    private Direction lastFacing;
    private final Map<String, Long> revisions = new LinkedHashMap<>();
    private final Map<String, Boolean> enabled = new LinkedHashMap<>();

    // A face change or a transient lookup can leave a neighbour with a stale
    // connection even when the group's overall availability hasn't changed.
    private final Set<String> dirtyGroups = new java.util.HashSet<>();

    void watch(java.util.function.Supplier<VisualVariables> source) {
        for (var rule : rules.values()) {
            if (rule.when().equals("true"))
                continue;
            var variables = source.get();
            var condition = VisualCondition.compile(rule.when(),
                variables.defaults());
            variables.subscribe(condition.variables(),
                key -> host.requests.schedule());
        }
    }

    void revoke(String endpoint) {
        for (var entry : rules.entrySet())
            if (entry.getValue().endpoint().equals(endpoint))
                revisions.merge(entry.getKey(), 1L, Long::sum);
    }

    void refresh() {
        if (inventory == null)
            return;
        var level = host.getLevel();
        var changed = new java.util.HashSet<BlockPos>();
        boolean rotated = lastFacing != null && lastFacing != host.facing();
        lastFacing = host.facing();
        for (var group : inventory.groups()) {
            boolean next = group.available();
            var before = enabled.put(group.id(), next);
            boolean dirty = dirtyGroups.remove(group.id());
            if (before == null || before != next || rotated || dirty) {
                if (!next || rotated)
                    revisions.merge(group.id(), 1L, Long::sum);
                changed.add(group.origin(host.getBlockPos()));
            }
        }
        if (!changed.isEmpty()) {
            for (var pos : changed) {
                if (!level.hasChunkAt(pos))
                    continue;
                level.invalidateCapabilities(pos);
                var state = level.getBlockState(pos);
                // Pipes can derive their arms from updateShape even when the
                // port block is unchanged.
                if (pos.equals(host.getBlockPos())
                    || state.getBlock() instanceof MachineExtensionBlock) {
                    notifyNeighbours(level, pos, state);
                }
            }
            FeatureSync.send(host);
        }
    }

    // A remote port can sit on the outer edge of the loaded area. Both
    // vanilla notification passes read the destination block unconditionally.
    static void notifyNeighbours(Level level, BlockPos pos, BlockState state) {
        var sides = EnumSet.allOf(Direction.class);
        sides.removeIf(side -> !level.hasChunkAt(pos.relative(side)));
        if (sides.size() == 6) {
            state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
            level.updateNeighborsAt(pos, state.getBlock());
            return;
        }
        // Preserve vanilla's distinct shape and neighbour update orders.
        for (var side : List.of(Direction.WEST, Direction.EAST, Direction.NORTH,
            Direction.SOUTH, Direction.DOWN, Direction.UP))
            if (sides.contains(side))
                level.neighborShapeChanged(side.getOpposite(), state,
                    pos.relative(side), pos, Block.UPDATE_ALL,
                    Block.UPDATE_LIMIT);
        if (EventHooks.onNeighborNotify(level, pos, state, sides.clone(), false)
            .isCanceled())
            return;
        for (var side : NeighborUpdater.UPDATE_ORDER)
            if (sides.contains(side))
                level.neighborChanged(pos.relative(side), state.getBlock(),
                    pos);
    }

    void saveClient(CompoundTag tag) {
        if (inventory == null)
            return;
        var state = new CompoundTag();
        for (var group : inventory.groups())
            state.putBoolean(group.id(), group.available());
        tag.put("active_ports", state);
    }

    void loadClient(CompoundTag tag) {
        if (inventory == null)
            return;
        var state = tag.getCompound("active_ports");
        for (var group : inventory.groups())
            enabled.put(group.id(), state.getBoolean(group.id()));
    }

    MachinePorts(DefinedMachineEntity host) {
        this.host = host;
    }

    static void register(RegisterCapabilitiesEvent event,
        MachineDefinition machine) {
        var blocks = new ArrayList<Block>();
        if (machine.behavior().automation().explicitController())
            blocks.add(BuiltInRegistries.BLOCK.get(machine.id()));
        for (var spec : machine.behavior().extensions())
            if (machine.behavior().automation().ports().stream()
                .anyMatch(p -> spec.id().equals(p.endpoint())))
                blocks.add(BuiltInRegistries.BLOCK.get(spec.block()));
        var targets = blocks.toArray(Block[]::new);
        var rules = machine.behavior().automation().ports();
        AutomationPorts.customGroups(machine).stream()
            .filter(group -> rules.stream()
                .anyMatch(rule -> rule.group().equals(group.id())))
            .map(ResourceGroup::type).distinct()
            .forEach(type -> registerCustom(event, targets, type));
        event
            .registerBlock(
                Capabilities.ItemHandler.BLOCK, (level, pos, state, entity,
                    side) -> lookup(level, pos, side, ResourceType.ITEMS),
                targets);
        event.registerBlock(
            Capabilities.FluidHandler.BLOCK, (level, pos, state, entity,
                side) -> lookup(level, pos, side, ResourceType.FLUIDS),
            targets);
        event.registerBlock(
            Capabilities.EnergyStorage.BLOCK, (level, pos, state, entity,
                side) -> lookup(level, pos, side, ResourceType.ENERGY),
            targets);
    }

    private static <T> void registerCustom(RegisterCapabilitiesEvent event,
        Block[] targets, ResourceType<T> type) {
        event.registerBlock(MachinePortAdapters.require(type).capability(),
            (level, pos, state, entity, side) -> lookup(level, pos, side, type),
            targets);
    }

    /**
     * The inventory is shared. Only groups belonging to this endpoint may be
     * used.
     */
    public record Access(DefinedMachineEntity owner, String endpoint) {
        public AutomationInventory inventory() {
            return owner.ports.inventory;
        }
        public List<ResourceGroup<?>> groups() {
            return inventory().groups().stream()
                .filter(g -> g.endpoint().equals(endpoint)).toList();
        }
    }

    public static Access at(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos))
            return null;
        var state = level.getBlockState(pos);
        String endpoint = "";
        if (state.getBlock() instanceof MachineExtensionBlock part) {
            var base = part.owner(level, state, pos);
            if (base == null)
                return null;
            endpoint = part.spec().id();
            pos = base;
        } else if (!(state.getBlock() instanceof DefinedMachineBlock))
            return null;
        if (!(level.getBlockEntity(pos) instanceof DefinedMachineEntity host)
            || host.isRemoved() || host.ports.inventory == null)
            return null;
        return new Access(host, endpoint);
    }

    // Legacy controller handlers preserve every physical index. Port-local
    // filters
    // must not be installed on the shared store where they would affect
    // extensions.
    boolean acceptsItem(int slot, Object value) {
        if (inventory == null)
            return true;
        var address = host.items.address(slot);
        int group = inventory.index(address.inventory());
        return group >= 0 && inventory.acceptsResource(group, value);
    }

    boolean acceptsFluid(int tank, Object value) {
        if (inventory == null)
            return true;
        for (var group : inventory.groups())
            if (group.endpoint().isEmpty()
                && group.type() == ResourceType.FLUIDS && group.contains(tank))
                return inventory.acceptsResource(inventory.index(group.id()),
                    value);
        return false;
    }

    private static <T> T lookup(Level level, BlockPos pos, Direction side,
        ResourceType<T> type) {
        var access = at(level, pos);
        if (access == null)
            return null;
        var ports = access.owner.ports;
        var views = access.groups().stream()
            .filter(g -> g.type() == type && ports.exposed(g, side))
            .map(g -> type.handlerType().cast(g.port(side))).toList();
        if (views.isEmpty())
            return null;
        if (views.size() == 1)
            return views.getFirst();
        if (type == ResourceType.ITEMS)
            return type.handlerType().cast(CombinedPorts.items(views.stream()
                .map(ResourceType.ITEMS.handlerType()::cast).toList()));
        if (type == ResourceType.FLUIDS)
            return type.handlerType().cast(CombinedPorts.fluids(views.stream()
                .map(ResourceType.FLUIDS.handlerType()::cast).toList()));
        return MachinePortAdapters.require(type).combine(views);
    }

    private boolean exposed(ResourceGroup<?> group, Direction side) {
        var rule = rules.get(group.id());
        if (!host.getLevel().isClientSide
            && group.available() != enabled.getOrDefault(group.id(), false))
            dirtyGroups.add(group.id());
        return (side != null || rule.unsided())
            && group.mode(side) != IoMode.DISABLED;
    }

    private boolean active(String id, Port port) {
        var level = host.getLevel();
        if (level != null && level.isClientSide)
            return enabled.getOrDefault(id, false);
        return level != null && !host.isRemoved()
            && (port.when().equals("true")
                || host.features.condition(port.when()))
            && level.hasChunkAt(host.getBlockPos())
            && level.getBlockEntity(host.getBlockPos()) == host
            && (port.endpoint().isEmpty()
                || host.hasExtension(port.endpoint()));
    }

    AutomationInventory bind(List<ResourceGroup<?>> sources) {
        var layout = host.definition.behavior().automation();
        var groups = new ArrayList<ResourceGroup<?>>();
        for (var ext : host.definition.behavior().extensions())
            extensions.put(ext.id(), ext);
        if (!layout.explicitController())
            for (var source : sources)
                groups.add(bind(source,
                    new Port("", source.id(), Set.of(RelativeFace.values()),
                        source.supported(), true, true, true, "true")));
        var available = new ArrayList<ResourceGroup<?>>(sources);
        available.addAll(AutomationPorts.customGroups(host.definition));
        for (var rule : layout.ports()) {
            var source = available.stream()
                .filter(s -> s.id().equals(rule.group())).findFirst()
                .orElseThrow();
            groups.add(bind(source, rule));
        }
        return inventory = new AutomationInventory(host, groups, group -> {
            if (host.getLevel() != null && !host.getLevel().isClientSide) {
                dirtyGroups.add(group.id());
                host.requests.schedule();
            }
        });
    }

    private static String key(Port port) {
        if (port.endpoint().isEmpty())
            return port.group();
        return "port_" + java.util.UUID
            .nameUUIDFromBytes((port.endpoint() + "/" + port.group())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private <T> ResourceGroup<T> bind(ResourceGroup<T> source, Port port) {
        String id = key(port);
        var extension = extensions.get(port.endpoint());
        if (rules.putIfAbsent(id, port) != null)
            throw new IllegalArgumentException("Duplicate port " + id);
        // Implicit controllers pass their legacy mode explicitly above.
        var mode = port.mode() != null
            ? port.mode()
            : source.type() == ResourceType.ENERGY
                ? host.definition.power().portMode()
                : source.supported();
        var unavailable = java.util.EnumSet.allOf(RelativeFace.class);
        unavailable.removeAll(port.sides());
        var group = new ResourceGroup<>(id, source.name(), source.colour(),
            source.type(), mode, source.members(), source.highlights(),
            new SideConfig(mode).constrain(unavailable, port.configurable()))
            .endpoint(port.endpoint(), source.id()).addons(port.addons());
        group
            .location(
                () -> extension == null
                    ? host.getBlockPos()
                    : host.getBlockPos()
                        .offset(extension.offset(host.facing())),
                () -> active(id, port));
        if (!source.inventory().isEmpty())
            group.inventory(source.inventory());
        if (source.type() == ResourceType.ENERGY)
            group.energySource(host.energy);
        return group.bind(
            () -> extension == null
                ? host.facing()
                : extension.facing(host.facing()),
            side -> source.type().handlerType().cast(view(group, side)));
    }

    private <T> Object view(ResourceGroup<T> group, Direction side) {
        int index = inventory.index(group.id());
        java.util.function.Predicate<Object> accepts = stack -> inventory
            .acceptsResource(index, stack);
        var members = group.members();
        var mode = group.supported();
        long revision = revisions.getOrDefault(group.id(), 0L);
        var origin = group.origin(host.getBlockPos());
        java.util.function.BooleanSupplier valid = () -> revision == revisions
            .getOrDefault(group.id(), 0L)
            && origin.equals(group.origin(host.getBlockPos()))
            && group.mode(side) != IoMode.DISABLED;
        if (group.type() == ResourceType.ITEMS) {
            var handler = host.items.inventory(group.inventory())
                .view(i -> group.mode(side));
            return PortViews.items(() -> valid.getAsBoolean() ? handler : null,
                mode.canInsert(), mode.canExtract(), members, accepts);
        }
        if (group.type() == ResourceType.FLUIDS) {
            var handler = host.fluids.view(
                i -> group.contains(i) ? group.mode(side) : IoMode.DISABLED,
                accepts::test);
            return PortViews.fluids(() -> valid.getAsBoolean() ? handler : null,
                mode.canInsert(), mode.canExtract(), members);
        }
        if (group.type() != ResourceType.ENERGY)
            return MachinePortAdapters.require(group.type()).view(host, group,
                side,
                () -> valid.getAsBoolean() ? group.mode(side) : IoMode.DISABLED,
                value -> valid.getAsBoolean() && accepts.test(value));
        var handler = host.energy.view(() -> ResourceGroup
            .intersect(group.mode(side), host.energyLimit(side)));
        return PortViews.energy(() -> valid.getAsBoolean() ? handler : null,
            mode.canInsert(), mode.canExtract());
    }
}
