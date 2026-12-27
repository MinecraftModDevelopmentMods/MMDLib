package zone.moddev.mc.lib.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import zone.moddev.mc.lib.gui.runtime.MachineMenu;

/**
 * Register during client setup. Providers append lines only while the matching
 * machine menu is open.
 */
@EventBusSubscriber(modid = "mmdlib", value = Dist.CLIENT)
public final class MachineItemTooltips {
    private MachineItemTooltips() {
    }

    @FunctionalInterface
    public interface Provider<T extends BlockEntity> {
        void append(T machine, Player player, ItemStack stack,
            Consumer<Component> lines);
    }

    private static final List<Provider<BlockEntity>> PROVIDERS = new CopyOnWriteArrayList<>();

    public static <T extends BlockEntity> void register(Class<T> type,
        Provider<T> provider) {
        PROVIDERS.add((machine, player, stack, lines) -> {
            if (type.isInstance(machine))
                provider.append(type.cast(machine), player, stack, lines);
        });
    }

    /**
     * Target one XML machine even when many blocks share the same entity class.
     */
    public static void register(ResourceLocation block,
        Provider<BlockEntity> provider) {
        PROVIDERS.add((machine, player, stack, lines) -> {
            if (block.equals(BuiltInRegistries.BLOCK
                .getKey(machine.getBlockState().getBlock())))
                provider.append(machine, player, stack, lines);
        });
    }

    @SubscribeEvent
    static void append(ItemTooltipEvent event) {
        var player = event.getEntity();
        if (player == null
            || !(player.containerMenu instanceof MachineMenu menu)
            || menu.blockEntity == null || menu.blockEntity.isRemoved()
            || event.getItemStack().isEmpty())
            return;
        for (var provider : PROVIDERS)
            provider.append(menu.blockEntity, player, event.getItemStack(),
                event.getToolTip()::add);
    }
}
