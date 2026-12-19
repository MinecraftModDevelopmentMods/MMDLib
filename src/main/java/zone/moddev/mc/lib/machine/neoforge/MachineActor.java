package zone.moddev.mc.lib.machine.neoforge;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * A synchronous, server-thread scope for a shared fake player. Supply a
 * detached working stack.
 */
public final class MachineActor implements AutoCloseable {
    private final ServerLevel level;
    private final FakePlayer player;
    private final Vec3 position;
    private final ItemStack hand;

    public MachineActor(ServerLevel level, GameProfile profile, BlockPos origin,
        ItemStack workingStack) {
        this.level = level;
        player = FakePlayerFactory.get(level, profile);
        position = player.position();
        hand = player.getMainHandItem();
        player.setPos(Vec3.atCenterOf(origin));
        player.setItemInHand(InteractionHand.MAIN_HAND, workingStack);
    }

    public FakePlayer player() {
        return player;
    }

    public static boolean mayInteract(ServerLevel level, FakePlayer player,
        BlockPos pos) {
        return !level.captureBlockSnapshots && !level.restoringBlockSnapshots
            && !level.isOutsideBuildHeight(pos)
            && level.getWorldBorder().isWithinBounds(pos)
            && level.hasChunkAt(pos) && player.mayBuild()
            && level.mayInteract(player, pos);
    }

    public boolean mayInteract(BlockPos pos) {
        return mayInteract(level, player, pos);
    }

    /**
     * Fire protection events without performing the break. Reject changes made
     * by listeners.
     */
    public boolean allowBreak(BlockPos pos, BlockState expected) {
        // The break listener redirects these parts immediately to a real
        // controller
        // break. They cannot be approved as a single-cell automated harvest.
        if (expected.getBlock() instanceof MachineExtensionBlock part
            && part.spec().breakController())
            return false;
        return mayInteract(pos) && level.getBlockState(pos) == expected
            && !CommonHooks.fireBlockBreak(level,
                player.gameMode.getGameModeForPlayer(), player, pos, expected)
                .isCanceled()
            && mayInteract(pos) && level.getBlockState(pos) == expected;
    }

    // The routing listener still claims matching interactions during preflight,
    // but must not execute the held item's action. Nested probes restore the
    // caller.
    private static final ThreadLocal<FakePlayer> PROBING = new ThreadLocal<>();

    static boolean probing(ServerPlayer player) {
        return PROBING.get() == player;
    }

    public boolean allowBlockUse(BlockHitResult hit) {
        var pos = hit.getBlockPos();
        if (!mayInteract(pos))
            return false;
        var previous = PROBING.get();
        PROBING.set(player);
        try {
            var event = CommonHooks.onRightClickBlock(player,
                InteractionHand.MAIN_HAND, pos, hit);
            return !event.isCanceled() && !event.getUseBlock().isFalse()
                && mayInteract(pos);
        } finally {
            if (previous == null)
                PROBING.remove();
            else
                PROBING.set(previous);
        }
    }

    @Override
    public void close() {
        player.setItemInHand(InteractionHand.MAIN_HAND, hand);
        player.setPos(position);
    }
}
