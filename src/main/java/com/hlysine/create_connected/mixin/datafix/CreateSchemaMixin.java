package com.hlysine.create_connected.mixin.datafix;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.datafixers.DSL;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.datafixers.types.templates.TypeTemplate;
import com.zurrtum.create.datafix.schemas.V1_21_8;
import net.minecraft.util.datafix.fixes.References;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Tells the world upgrader that a shear pin's {@code Bracket} is a block state. Minecraft 26.3 renamed
 * the fields of saved block states; Create Fly lists its own block entities here, and the shear pin,
 * which keeps its bracket the same way under its own id, would lose it when a 26.2 world is opened.
 * Copycats need nothing: they are saved as {@code create:copycat}.
 */
@Mixin(value = V1_21_8.class, remap = false)
public class CreateSchemaMixin {
    @ModifyReturnValue(method = "registerBlockEntities", at = @At("RETURN"))
    private Map<String, Supplier<TypeTemplate>> create_connected$registerShearPin(Map<String, Supplier<TypeTemplate>> map, Schema schema) {
        // Optional, because most shear pins have no bracket.
        schema.register(map, "create_connected:shear_pin", () -> DSL.optionalFields("Bracket", References.BLOCK_STATE.in(schema)));
        return map;
    }
}
