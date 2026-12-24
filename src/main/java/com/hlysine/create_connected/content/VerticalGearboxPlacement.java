package com.hlysine.create_connected.content;

import com.zurrtum.create.catnip.data.Iterate;
import com.zurrtum.create.content.kinetics.base.IRotate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

/**
 * Lays a gearbox on its side, facing the shafts around it or the player.
 *
 * <p>The vertical gearbox items used to correct the block after placing it, from
 * {@code BlockItem.updateCustomBlockEntityTag}. That hook is static in 26.3, so the axis is decided
 * before the block is placed, the way Create Fly's own {@code VerticalGearboxItem} does.
 */
public final class VerticalGearboxPlacement {
    private VerticalGearboxPlacement() {
    }

    public static @Nullable BlockState orient(BlockPlaceContext context, @Nullable BlockState state) {
        if (state == null)
            return null;
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Axis preferred = null;
        for (Direction side : Iterate.horizontalDirections) {
            BlockPos neighbour = pos.relative(side);
            BlockState neighbourState = level.getBlockState(neighbour);
            if (!(neighbourState.getBlock() instanceof IRotate rotate)
                    || !rotate.hasShaftTowards(level, neighbour, neighbourState, side.getOpposite()))
                continue;
            if (preferred != null && preferred != side.getAxis()) {
                preferred = null;
                break;
            }
            preferred = side.getAxis();
        }

        if (preferred != null)
            return state.setValue(BlockStateProperties.AXIS, preferred == Axis.X ? Axis.Z : Axis.X);
        Player player = context.getPlayer();
        return player == null ? state
                : state.setValue(BlockStateProperties.AXIS, player.getDirection().getClockWise().getAxis());
    }
}
