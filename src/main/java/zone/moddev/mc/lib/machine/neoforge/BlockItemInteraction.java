package zone.moddev.mc.lib.machine.neoforge;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.context.UseOnContext;

import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Register on any item through RegisterCapabilitiesEvent.registerItem. A
 * recognized click takes precedence over opening the block or placing the held
 * item. Unrecognized clicks retain the usual block, receiver and item fallback
 * chain. Providers must be stateless.
 */
public interface BlockItemInteraction {
    ItemCapability<BlockItemInteraction, Void> CAPABILITY = ItemCapability
        .createVoid(ResourceLocation.parse("mmdlib:block_interaction"),
            BlockItemInteraction.class);

    /** Pure prediction, evaluated on both sides. */
    boolean matches(UseOnContext context);
    /**
     * Called only on the server. The provider owns the stack and any exchange
     * or feedback.
     */
    void perform(ServerPlayer player, UseOnContext context);

    static void route(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getUseItem().isFalse()
            || event.getUseBlock().isFalse() || event.getEntity().isSpectator())
            return;
        var stack = event.getItemStack();
        if (stack.isEmpty())
            return;
        var provider = stack.getCapability(CAPABILITY);
        if (provider == null)
            return;
        var context = new UseOnContext(event.getEntity(), event.getHand(),
            event.getHitVec());
        var level = event.getLevel();
        if (!level.hasChunkAt(event.getPos()) || !provider.matches(context))
            return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult
            .sidedSuccess(level.isClientSide()));
        if (event.getEntity() instanceof ServerPlayer server
            && !MachineActor.probing(server)
            && level.mayInteract(server, event.getPos()) && server.mayUseItemAt(
                event.getPos(), event.getHitVec().getDirection(), stack))
            provider.perform(server, context);
    }
}
