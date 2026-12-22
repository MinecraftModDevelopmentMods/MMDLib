package zone.moddev.mc.lib.gui.runtime;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import zone.moddev.mc.lib.common.item.BasicFilterMenu;
import zone.moddev.mc.lib.gui.Screens;

/** Registration and explicit block-right-click opening. */
public final class ScreenRuntime {
    private static final DeferredRegister<MenuType<?>> REGISTER = DeferredRegister
        .create(Registries.MENU, "mmdlib");
    public static final DeferredHolder<MenuType<?>, MenuType<MachineMenu>> MENUS = REGISTER
        .register("machine", () -> IMenuTypeExtension.create(MachineMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<BasicFilterMenu>> BASIC_ADDON = REGISTER
        .register("basic_addon",
            () -> IMenuTypeExtension.create(BasicFilterMenu::client));
    public static zone.moddev.mc.lib.gui.layout.TextMeasure textMeasure = text -> text
        .key().length() * 6;

    private ScreenRuntime() {
    }

    public static void register(IEventBus bus) {
        REGISTER.register(bus);
        bus.addListener(
            zone.moddev.mc.lib.gui.runtime.network.NetworkRegistry.GLOBAL::install);
    }

    /**
     * Checks extension contracts and limits before any screen can be opened.
     */
    public static void validate() {
        var callbacks = zone.moddev.mc.lib.api.MaterialExtensions.GLOBAL
            .events().callbacks();
        for (var bound : Screens.all().values()) {
            var screen = bound.screen();
            if (screen.elements().size() > 4096)
                throw new zone.moddev.mc.lib.gui.load.ScreenException(
                    screen.source(), 0, "At most 4096 elements are supported");
            for (var e : screen.elements()) {
                var c = e.common();
                for (var id : e.clickCallbacks())
                    requireCallback(callbacks, id,
                        zone.moddev.mc.lib.api.MaterialEventTypes.GUI_CLICK,
                        screen, e);
                c.onHover()
                    .ifPresent(id -> requireCallback(callbacks, id,
                        zone.moddev.mc.lib.api.MaterialEventTypes.GUI_HOVER,
                        screen, e));
            }
        }
    }

    private static void requireCallback(
        java.util.Map<net.minecraft.resources.ResourceLocation, zone.moddev.mc.lib.common.types.MMDLibEventCallback<?>> callbacks,
        net.minecraft.resources.ResourceLocation id,
        zone.moddev.mc.lib.api.MaterialEvent<?> event,
        zone.moddev.mc.lib.gui.model.Screen screen,
        zone.moddev.mc.lib.gui.model.Element element) {
        var callback = callbacks.get(id);
        if (callback == null || !callback.event().equals(event))
            throw new zone.moddev.mc.lib.gui.load.ScreenException(
                screen.source(), element.common().line(),
                id + " must be a " + event.name() + " handler");
    }

    public static String fingerprint(
        zone.moddev.mc.lib.gui.model.Screen screen) {
        return screen.fingerprint() + "|"
            + zone.moddev.mc.lib.gui.value.ValueTypeRegistry.GLOBAL
                .fingerprint();
    }

    /**
     * Includes host storage/group configuration even when it produces an
     * identical screen.
     */
    public static String fingerprint(zone.moddev.mc.lib.gui.model.Screen screen,
        BlockEntity entity) {
        var definition = entity instanceof ScreenHost host
            ? host.screenDefinitionFingerprint()
            : "";
        var drawers = zone.moddev.mc.lib.gui.drawer.DrawerRegistry.GLOBAL
            .resolve(new zone.moddev.mc.lib.gui.drawer.DrawerRegistry.Context(
                screen, zone.moddev.mc.lib.gui.layout.TextMeasure.NONE,
                entity instanceof ScreenHost host ? host : null));
        definition += "|drawers:" + drawers;
        try {
            return java.util.HexFormat.of()
                .formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest((fingerprint(screen) + "|" + definition + "|"
                        + zone.moddev.mc.lib.gui.runtime.component.MenuComponentRegistry.GLOBAL
                            .fingerprint())
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public static boolean open(Player player, BlockEntity entity) {
        return entity != null && open(player, entity, entity.getBlockPos());
    }

    /**
     * Opens at a host-authorized physical member without weakening controller
     * identity checks.
     */
    public static boolean open(Player player, BlockEntity entity,
        net.minecraft.core.BlockPos anchor) {
        if (entity == null)
            return false;
        if (!player.level().isClientSide
            && (entity.isRemoved() || entity.getLevel() != player.level()
                || !player.level().hasChunkAt(entity.getBlockPos())
                || player.level().getBlockEntity(entity.getBlockPos()) != entity
                || !player.level().hasChunkAt(anchor)
                || !player.canInteractWithBlock(anchor, 4.0)
                || !(entity instanceof ScreenHost host
                    ? host.screenInteractionAnchor(anchor)
                    : anchor.equals(entity.getBlockPos()))))
            return false;
        var bound = Screens
            .get(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()));
        if (bound.isEmpty()
            || !bound.get().blockEntityClass().isInstance(entity))
            return false;
        if (player instanceof ServerPlayer server) {
            // A reachable part may be far from its controller. The client
            // constructs the menu from the controller's block entity.
            if (!anchor.equals(entity.getBlockPos())
                && !server.serverLevel().getChunkSource().chunkMap
                    .getPlayers(new ChunkPos(entity.getBlockPos()), false)
                    .contains(server))
                return false;
            long session = java.util.concurrent.ThreadLocalRandom.current()
                .nextLong();
            var text = bound.get().screen().title();
            Component title = text.fallback()
                .map(f -> Component.translatableWithFallback(text.key(), f))
                .orElseGet(() -> Component.translatable(text.key()));
            server.openMenu(
                new SimpleMenuProvider((id, inventory, p) -> new MachineMenu(id,
                    inventory, entity, session, anchor), title),
                buf -> {
                    buf.writeBlockPos(entity.getBlockPos());
                    buf.writeUtf(fingerprint(bound.get().screen(), entity));
                    buf.writeLong(session);
                    buf.writeBlockPos(anchor);
                });
        }
        return true;
    }
}
