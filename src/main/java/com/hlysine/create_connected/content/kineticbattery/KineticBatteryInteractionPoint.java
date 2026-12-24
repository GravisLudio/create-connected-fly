package com.hlysine.create_connected.content.kineticbattery;

import com.hlysine.create_connected.registries.CCBlocks;
import com.zurrtum.create.content.kinetics.mechanicalArm.AllArmInteractionPointTypes;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class KineticBatteryInteractionPoint extends AllArmInteractionPointTypes.DepositOnlyArmInteractionPoint {
    public KineticBatteryInteractionPoint(ArmInteractionPointType type, Level level, BlockPos pos, BlockState state) {
        super(type, level, pos, state);
    }

    // What does not fit goes to dropItem, which the arm drops itself, as Create Fly's BlazeBurnerPoint does.

    @Override
    public int countSpace(ArmBlockEntity armBlockEntity, ItemStack stack, int count) {
        ItemStack input = stack.copyWithCount(count);
        KineticBatteryBlock.tryInsert(cachedState, level, pos, input, false, true);
        return count - input.getCount();
    }

    @Override
    public int insert(ArmBlockEntity armBlockEntity, ItemStack stack, int count) {
        ItemStack input = stack.copyWithCount(count);
        ChargeTransfer res = KineticBatteryBlock.tryInsert(cachedState, level, pos, input, false, false);
        if (res.result() instanceof InteractionResult.Success && !res.leftover().isEmpty())
            dropItem = res.leftover();
        return count - input.getCount();
    }

    public static class Type extends ArmInteractionPointType {
        @Override
        public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
            return CCBlocks.KINETIC_BATTERY.has(state);
        }

        @Override
        public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
            return new KineticBatteryInteractionPoint(this, level, pos, state);
        }
    }
}
