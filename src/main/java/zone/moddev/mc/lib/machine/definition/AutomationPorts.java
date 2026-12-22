package zone.moddev.mc.lib.machine.definition;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import zone.moddev.mc.lib.api.automation.ResourceGroup;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;
import zone.moddev.mc.lib.machine.presentation.VisualCondition;

/**
 * The empty endpoint ID denotes the controller. An explicit empty list closes
 * it.
 */
public record AutomationPorts(boolean explicitController, List<Port> ports) {
    public static final AutomationPorts DEFAULT = new AutomationPorts(false,
        List.of());
    public AutomationPorts {
        ports = List.copyOf(ports);
    }
    public boolean declared() {
        return explicitController || !ports.isEmpty();
    }

    public record Port(String endpoint, String group, Set<RelativeFace> sides,
        IoMode mode, boolean configurable, boolean addons, boolean unsided,
        String when) {
        public Port {
            sides = Set.copyOf(sides);
        }
    }

    private static final java.util.Map<ResourceType<?>, Function<MachineDefinition, ? extends List<? extends ResourceGroup<?>>>> SOURCES = new java.util.LinkedHashMap<>();

    /**
     * Loader-side descriptions installed by the platform's capability adapters.
     */
    public static synchronized <T> void registerGroups(ResourceType<T> type,
        Function<MachineDefinition, List<ResourceGroup<T>>> factory) {
        if (type == ResourceType.ITEMS || type == ResourceType.FLUIDS
            || type == ResourceType.ENERGY || SOURCES.putIfAbsent(type,
                java.util.Objects.requireNonNull(factory)) != null)
            throw new IllegalArgumentException(
                "Duplicate machine port type " + type.id());
    }

    public static List<ResourceGroup<?>> customGroups(
        MachineDefinition definition) {
        var result = new ArrayList<ResourceGroup<?>>();
        for (var entry : SOURCES.entrySet()) {
            for (var group : entry.getValue().apply(definition)) {
                if (group.type() != entry.getKey()
                    || !group.endpoint().isEmpty())
                    throw new IllegalArgumentException(
                        "Invalid machine port source " + group.id());
                result.add(group);
            }
        }
        return List.copyOf(result);
    }

    public void validate(MachineDefinition definition,
        java.util.Map<String, Object> defaults) {
        if (!declared())
            return;
        var available = new java.util.LinkedHashMap<String, IoMode>();
        for (var group : definition.groups())
            if (group.automation())
                available.put(group.id(), group.mode());
        if (definition.fluids() != null)
            for (var group : definition.fluids().groups())
                if (group.automation())
                    available.put(group.id(), group.mode());
        if (definition.power() != null)
            available.put("energy", definition.power().portMode());
        int implicit = explicitController ? 0 : available.size();
        for (var group : customGroups(definition)) {
            String id = group.id();
            if (id.equals("energy")
                || definition.groups().stream().anyMatch(g -> g.id().equals(id))
                || definition.fluids() != null && definition.fluids().groups()
                    .stream().anyMatch(g -> g.id().equals(id))
                || definition.ghosts().stream().anyMatch(g -> g.id().equals(id))
                || available.putIfAbsent(id, group.supported()) != null)
                throw new IllegalArgumentException(
                    "Conflicting custom port group " + id);
        }
        var keys = new java.util.HashSet<String>();
        for (var port : ports) {
            var allowed = available.get(port.group());
            if (allowed == null || allowed == IoMode.DISABLED)
                throw new IllegalArgumentException(
                    "Unknown or manual automation group " + port.group());
            if (port.mode() != null
                && (port.mode().canInsert() && !allowed.canInsert()
                    || port.mode().canExtract() && !allowed.canExtract()))
                throw new IllegalArgumentException(
                    "Port exceeds permissions of " + port.group());
            if (!keys.add(port.endpoint() + "/" + port.group()))
                throw new IllegalArgumentException(
                    "Duplicate port " + port.group());
            VisualCondition.compile(port.when(), defaults);
        }
        if (ports.size() + implicit > 256)
            throw new IllegalArgumentException("Too many automation ports");
    }

    static Set<RelativeFace> faces(String text) {
        var result = java.util.EnumSet.noneOf(RelativeFace.class);
        for (String token : text.trim().split("\\s+")) {
            switch (token) {
                case "all" ->
                    result.addAll(java.util.EnumSet.allOf(RelativeFace.class));
                case "horizontal" -> result.addAll(
                    java.util.EnumSet.of(RelativeFace.FRONT, RelativeFace.BACK,
                        RelativeFace.LEFT, RelativeFace.RIGHT));
                default -> result.add(RelativeFace
                    .valueOf(token.toUpperCase(java.util.Locale.ROOT)));
            }
        }
        return result;
    }
}
