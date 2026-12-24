package com.hlysine.create_connected.content.kineticbattery;

import com.hlysine.create_connected.registries.CCBlocks;
import com.zurrtum.create.content.kinetics.mechanicalArm.AllArmInteractionPointTypes;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.zurrtum.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class KineticBatteryInteractionPoint extends AllArmInteractionPointTypes.DepositOnlyArmInteractionPoint {
    public KineticBatteryInteractionPoint(ArmInteractionPointType type, Level level, BlockPos pos, BlockState state) {
        super(type, level, pos, state);
    }

    // Create Fly changed the arm's deposit API in 26.2-6.0.9-3, and this point serves both:
    //  - 6.0.9-3 on: countSpace + insert(arm, stack, int), and the leftover goes to dropItem, which
    //    the arm drops itself (as Create Fly's BlazeBurnerPoint does);
    //  - up to 6.0.9-2: insert(arm, stack, boolean) below. It has no @Override because the class it
    //    overrides is not the one compiled against, but on those versions the JVM still dispatches
    //    to it: same name and descriptor. Each version simply never calls the other's methods.

    public int countSpace(ArmBlockEntity armBlockEntity, ItemStack stack, int count) {
        ItemStack input = stack.copyWithCount(count);
        KineticBatteryBlock.tryInsert(cachedState, level, pos, input, false, true);
        return count - input.getCount();
    }

    public int insert(ArmBlockEntity armBlockEntity, ItemStack stack, int count) {
        ItemStack input = stack.copyWithCount(count);
        ChargeTransfer res = KineticBatteryBlock.tryInsert(cachedState, level, pos, input, false, false);
        if (res.result() instanceof InteractionResult.Success && !res.leftover().isEmpty())
            dropItem = res.leftover();
        return count - input.getCount();
    }

    public ItemStack insert(ArmBlockEntity armBlockEntity, ItemStack stack, boolean simulate) {
        ItemStack input = stack.copy();
        ChargeTransfer res =
                KineticBatteryBlock.tryInsert(cachedState, level, pos, input, false, simulate);
        ItemStack remainder = res.leftover();
        if (input.isEmpty()) {
            return remainder;
        } else {
            if (!simulate)
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), remainder);
            return input;
        }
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
