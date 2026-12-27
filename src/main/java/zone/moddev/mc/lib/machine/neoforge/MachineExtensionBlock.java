package zone.moddev.mc.lib.machine.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.event.level.BlockEvent;

import zone.moddev.mc.lib.machine.definition.MachineExtension;

/** No block entity, inventory, item or loot table. */
public final class MachineExtensionBlock extends Block {
    private final ResourceLocation controller;
    private final MachineExtension spec;
    private final ExtensionVisuals distant;

    private final java.util.Map<Direction, VoxelShape> outline = new java.util.EnumMap<>(
        Direction.class);

    @Override
    protected void createBlockStateDefinition(
        StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world,
        BlockPos pos, CollisionContext context) {
        var base = controllerPos(state, pos);
        if (world instanceof Level level && level.hasChunkAt(base)
            && level.getBlockEntity(base) instanceof DefinedMachineEntity host
            && belongsTo(state, host.getBlockState()))
            return host.extensionShape(spec,
                state.getValue(BlockStateProperties.FACING));
        return outline.getOrDefault(state.getValue(BlockStateProperties.FACING),
            Shapes.block());
    }

    MachineExtensionBlock(ResourceLocation controller, MachineExtension spec) {
        super(properties(spec));
        this.controller = controller;
        this.spec = spec;
        distant = spec.appearance().conditional()
            && ExtensionVisuals.needsSnapshot(spec.offset())
                ? new ExtensionVisuals()
                : null;
        registerDefaultState(defaultBlockState()
            .setValue(BlockStateProperties.FACING, Direction.NORTH));
        for (var box : spec.appearance().shapes())
            MachineShapeState.rotate(box).forEach(
                (face, shape) -> outline.merge(face, shape, Shapes::or));
    }
    void updateVisuals(Level level, BlockPos base, ModelData data,
        boolean removed) {
        if (distant == null)
            return;
        if (removed)
            distant.remove(level.getLightEngine(), base, data);
        else
            distant.publish(level.getLightEngine(), base, data);
    }

    public ModelData controllerModelData(BlockAndTintGetter region,
        BlockState state, BlockPos pos) {
        var base = controllerPos(state, pos);
        if (distant != null) {
            var data = distant.get(region.getLightEngine(), base);
            if (data != ModelData.EMPTY)
                return data;
        }
        return java.util.Objects.requireNonNullElse(region.getModelData(base),
            ModelData.EMPTY);
    }

    public BlockPos controllerPos(BlockState state, BlockPos pos) {
        return pos
            .subtract(spec.offset(state.getValue(BlockStateProperties.FACING)));
    }

    public boolean belongsTo(BlockState state, BlockState owner) {
        return owner.getBlock() instanceof DefinedMachineBlock block
            && controller.equals(BuiltInRegistries.BLOCK.getKey(block))
            && spec.facing(owner.getValue(block.facingProperty())) == state
                .getValue(BlockStateProperties.FACING);
    }

    public BlockState oriented(Direction facing) {
        return defaultBlockState().setValue(BlockStateProperties.FACING,
            spec.facing(facing));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos,
        BlockState next, boolean moving) {
        if (!level.isClientSide && !level.restoringBlockSnapshots
            && !next.is(this)) {
            var base = controllerPos(state, pos);
            if (level.hasChunkAt(base)
                && belongsTo(state, level.getBlockState(base))) {
                if (level
                    .getBlockEntity(base) instanceof DefinedMachineEntity owner)
                    owner.ports.revoke(spec.id());
                level.scheduleTick(base, level.getBlockState(base).getBlock(),
                    1);
            }
        }
        super.onRemove(state, level, pos, next, moving);
        level.invalidateCapabilities(pos);
    }

    // A horizontal extension can be unloaded when the controller is removed.
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos,
        BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        level.invalidateCapabilities(pos);
        var base = controllerPos(state, pos);
        if (!level.isClientSide && (base.getX() >> 4 != pos.getX() >> 4
            || base.getZ() >> 4 != pos.getZ() >> 4))
            level.scheduleTick(pos, this, 100);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos,
        RandomSource random) {
        var base = controllerPos(state, pos);
        if (level.hasChunkAt(base)
            && !belongsTo(state, level.getBlockState(base)))
            MachineNeighbours.remove(level, pos);
        else
            level.scheduleTick(pos, this, 100);
    }

    BlockPos owner(LevelReader level, BlockState state, BlockPos pos) {
        var base = controllerPos(state, pos);
        return level.hasChunkAt(base)
            && belongsTo(state, level.getBlockState(base)) ? base : null;
    }

    private BlockPos interaction(Level level, BlockState state, BlockPos pos,
        Player player) {
        var base = spec.interaction() ? owner(level, state, pos) : null;
        return base != null && level.mayInteract(player, base) ? base : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level,
        BlockPos pos, Player player, BlockHitResult hit) {
        var base = interaction(level, state, pos, player);
        return base == null
            ? InteractionResult.PASS
            : DefinedMachineBlock.useController(level, base, player, pos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state,
        Level level, BlockPos pos, Player player, InteractionHand hand,
        BlockHitResult hit) {
        var base = interaction(level, state, pos, player);
        return base == null
            ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
            : level.getBlockState(base).useItemOn(stack, level, player, hand,
                hit.withPosition(base));
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos,
        BlockState state) {
        var base = spec.pickController() ? owner(level, state, pos) : null;
        return base == null
            ? ItemStack.EMPTY
            : new ItemStack(level.getBlockState(base).getBlock());
    }

    static void redirectBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()
            || !(event.getState()
                .getBlock() instanceof MachineExtensionBlock part)
            || !part.spec.breakController()
            || !(event.getPlayer() instanceof ServerPlayer player))
            return;
        var level = player.serverLevel();
        if (level != event.getLevel())
            return;
        var pos = event.getPos();
        var base = part.controllerPos(event.getState(), pos);
        if (!level.hasChunkAt(base)) {
            event.setCanceled(true);
            return;
        }
        if (!part.belongsTo(event.getState(), level.getBlockState(base)))
            return;
        event.setCanceled(true);
        if (level.mayInteract(player, base))
            player.gameMode.destroyBlock(base);
    }

    public MachineExtension spec() {
        return spec;
    }
    private static Properties properties(MachineExtension spec) {
        var sound = switch (spec.sound()) {
            case "metal" -> SoundType.METAL;
            case "wood" -> SoundType.WOOD;
            case "glass" -> SoundType.GLASS;
            case "wool" -> SoundType.WOOL;
            default -> SoundType.STONE;
        };
        var props = Properties.of().strength(spec.hardness()).sound(sound)
            .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)
            .dynamicShape();
        return spec.collision() ? props : props.noCollission();
    }
}
