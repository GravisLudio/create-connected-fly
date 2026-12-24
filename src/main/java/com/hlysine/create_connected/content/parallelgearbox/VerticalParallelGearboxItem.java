package com.hlysine.create_connected.content.parallelgearbox;

import com.hlysine.create_connected.content.VerticalGearboxPlacement;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.jetbrains.annotations.Nullable;
import com.hlysine.create_connected.registries.CCBlocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

public class VerticalParallelGearboxItem extends BlockItem {

    public VerticalParallelGearboxItem(Properties builder) {
        // getDescriptionId is final in 26.2; a custom lang key is declared on the properties instead.
        super(CCBlocks.PARALLEL_GEARBOX.get(), builder.overrideDescription("item.create_connected.vertical_parallel_gearbox"));
    }

    
    @Override
    public void registerBlocks(@NotNull Map<Block, Item> map, @NotNull Item self) {
    }

    @Override
    protected @Nullable BlockState getPlacementState(@NotNull BlockPlaceContext context) {
        return VerticalGearboxPlacement.orient(context, super.getPlacementState(context));
    }

}
