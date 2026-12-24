package com.hlysine.create_connected.content.inventoryaccessport;

import com.zurrtum.create.foundation.item.ItemHelper;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.Container;
import com.zurrtum.create.infrastructure.items.ItemInventoryProvider;
import com.hlysine.create_connected.registries.CCBlockEntityTypes;
import com.zurrtum.create.content.equipment.wrench.IWrenchable;
import com.zurrtum.create.content.redstone.DirectedDirectionalBlock;
import com.zurrtum.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import com.zurrtum.create.foundation.block.NeighborUpdateListeningBlock;
import com.zurrtum.create.infrastructure.items.ItemInventory;
import org.jetbrains.annotations.NotNull;

public class InventoryAccessPortBlock extends DirectedDirectionalBlock
        implements IBE<InventoryAccessPortBlockEntity>, IWrenchable,
        NeighborUpdateListeningBlock, ItemInventoryProvider<InventoryAccessPortBlockEntity> {

    public static BooleanProperty ATTACHED = BlockStateProperties.ATTACHED;

    public InventoryAccessPortBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ATTACHED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> pBuilder) {
        super.createBlockStateDefinition(pBuilder.add(ATTACHED));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();

        Direction preferredFacing = null;
        for (Direction face : context.getNearestLookingDirections()) {
            BlockPos neighbour = context.getClickedPos().relative(face);
            // Upstream 1.3.4 (#316): do not face another port or bridge, only a real inventory.
            Container inventory = ItemHelper.getInventory(context.getLevel(), neighbour, null);
            if (inventory != null && !(inventory instanceof WrappedItemHandler)) {
                preferredFacing = face;
                break;
            }
        }

        if (preferredFacing == null) {
            Direction facing = context.getNearestLookingDirection();
            preferredFacing = context.getPlayer() != null && context.getPlayer()
                    .isShiftKeyDown() ? facing : facing.getOpposite();
        }

        if (preferredFacing.getAxis() == Axis.Y) {
            state = state.setValue(TARGET, preferredFacing == Direction.UP ? AttachFace.CEILING : AttachFace.FLOOR);
            preferredFacing = context.getHorizontalDirection();
        }

        return state.setValue(FACING, preferredFacing);
    }

    @Override
    public void onPlace(@NotNull BlockState state, @NotNull Level worldIn, @NotNull BlockPos pos, @NotNull BlockState oldState, boolean isMoving) {
        withBlockEntityDo(worldIn, pos, InventoryAccessPortBlockEntity::updateConnectedInventory);
    }

    /**
     * Was {@code IBlockExtension#onNeighborChange}, a NeoForge extension. Create Fly's
     * {@code NeighborUpdateListeningBlock} is the equivalent hook; it hands over the source block
     * and the moving flag, which the old signature did not carry.
     */
    @Override
    public void neighborUpdate(
            @NotNull BlockState state,
            @NotNull Level world,
            @NotNull BlockPos pos,
            @NotNull Block sourceBlock,
            @NotNull BlockPos fromPos,
            boolean isMoving
    ) {
        scheduleUpdate(world, pos);
    }

    /**
     * Redstone reaches the port through vanilla's neighbour update, not the hook above; without
     * this, powering or unpowering it did not connect or disconnect it until something else
     * changed next to it. Both paths defer to the next tick so the power level read is settled.
     * Upstream f12e4e97.
     */
    @Override
    protected void neighborChanged(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull Block block,
                                   @Nullable Orientation orientation, boolean isMoving) {
        super.neighborChanged(state, level, pos, block, orientation, isMoving);
        scheduleUpdate(level, pos);
    }

    private void scheduleUpdate(Level level, BlockPos pos) {
        if (level.isClientSide())
            return;
        if (!level.getBlockTicks().willTickThisTick(pos, this))
            level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(@NotNull BlockState state, @NotNull ServerLevel level, @NotNull BlockPos pos, @NotNull RandomSource random) {
        withBlockEntityDo(level, pos, InventoryAccessPortBlockEntity::updateConnectedInventory);
    }

    @Override
    public boolean hasAnalogOutputSignal(@NotNull BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(@NotNull BlockState blockState, @NotNull Level worldIn, @NotNull BlockPos pos, Direction side) {
        if (!blockState.getValue(ATTACHED)) return 0;
        BlockPos targetPos = pos.relative(DirectedDirectionalBlock.getTargetDirection(blockState));
        BlockState targetState = worldIn.getBlockState(targetPos);
        if (targetState.is(this)) return 0;
        return targetState.hasAnalogOutputSignal() ? targetState.getAnalogOutputSignal(worldIn, targetPos, side) : 0;
    }

    @Override
    public Class<InventoryAccessPortBlockEntity> getBlockEntityClass() {
        return InventoryAccessPortBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends InventoryAccessPortBlockEntity> getBlockEntityType() {
        return CCBlockEntityTypes.INVENTORY_ACCESS_PORT.get();
    }

    /** Replaces the NeoForge capability registration that lived in the block entity. */
    @Override
    public @Nullable Container getInventory(
            LevelAccessor world,
            BlockPos pos,
            BlockState state,
            InventoryAccessPortBlockEntity blockEntity,
            @Nullable Direction context
    ) {
        return blockEntity.getItemInventory();
    }
}

