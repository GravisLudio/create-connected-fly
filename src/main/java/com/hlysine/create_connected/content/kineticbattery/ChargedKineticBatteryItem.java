package com.hlysine.create_connected.content.kineticbattery;

import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionResult;
import com.hlysine.create_connected.registries.CCBlocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

@Deprecated(forRemoval = true, since = "1.3.0")
public class ChargedKineticBatteryItem extends BlockItem {

    public ChargedKineticBatteryItem(Properties builder) {
        // getDescriptionId is final in 26.2; a custom lang key is declared on the properties instead.
        super(CCBlocks.KINETIC_BATTERY.get(), builder.overrideDescription("item.create_connected.charged_kinetic_battery"));
    }

    
    @Override
    public void registerBlocks(@NotNull Map<Block, Item> map, @NotNull Item self) {
    }

    @Override
    public @NotNull InteractionResult place(@NotNull BlockPlaceContext context) {
        InteractionResult result = super.place(context);
        if (result.consumesAction()
                && context.getLevel().getBlockEntity(context.getClickedPos()) instanceof KineticBatteryBlockEntity battery)
            battery.setBatteryLevel(KineticBatteryBlockEntity.getMaxBatteryLevel());
        return result;
    }

}

