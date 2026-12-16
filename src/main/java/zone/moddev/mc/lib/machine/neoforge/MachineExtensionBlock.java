package zone.moddev.mc.lib.machine.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import zone.moddev.mc.lib.machine.definition.MachineExtension;

/** No block entity, inventory, item or loot table. */
public final class MachineExtensionBlock extends Block {
    private final ResourceLocation controller;
    private final MachineExtension spec;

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
        return outline.getOrDefault(state.getValue(BlockStateProperties.FACING),
            Shapes.block());
    }

    MachineExtensionBlock(ResourceLocation controller, MachineExtension spec) {
        super(properties(spec));
        this.controller = controller;
        this.spec = spec;
        registerDefaultState(defaultBlockState()
            .setValue(BlockStateProperties.FACING, Direction.NORTH));
        for (var box : spec.appearance().shapes())
            MachineShapeState.rotate(box).forEach(
                (face, shape) -> outline.merge(face, shape, Shapes::or));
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
