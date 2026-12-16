package zone.moddev.mc.lib.machine.definition;

import java.util.List;
import java.util.Set;

import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;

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
