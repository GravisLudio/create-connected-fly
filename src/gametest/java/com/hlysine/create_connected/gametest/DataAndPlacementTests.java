package com.hlysine.create_connected.gametest;

import com.hlysine.create_connected.CreateConnected;
import com.hlysine.create_connected.content.copycat.board.CopycatBoardBlock;
import com.hlysine.create_connected.content.dashboard.DashboardBlockEntity;
import com.hlysine.create_connected.content.kineticbattery.KineticBatteryBlockEntity;
import com.hlysine.create_connected.registries.CCBlocks;
import com.hlysine.create_connected.registries.CCItems;
import com.mojang.serialization.Dynamic;
import com.zurrtum.create.AllBlocks;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * What a Minecraft bump breaks without a compiler error: JSON whose format moved on (a loot table
 * that no longer parses is an empty one: the block drops nothing), and the items that decide their
 * block's state or block entity data while it is being placed.
 */
public class DataAndPlacementTests {
    private static final int DATA_VERSION_26_2 = 4903;
    private static final BlockPos POS = new BlockPos(2, 1, 2);

    @GameTest(maxTicks = 5)
    public void everyBlockDropsSomething(GameTestHelper helper) {
        List<String> empty = new ArrayList<>();
        int checked = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(CreateConnected.MODID) || block.getLootTable().isEmpty())
                continue;
            BlockState state = block.defaultBlockState();
            if (block instanceof CopycatBoardBlock)
                state = state.setValue(CopycatBoardBlock.UP, true); // drops one per face, and has none by default
            checked++;
            if (Block.getDrops(state, helper.getLevel(), helper.absolutePos(POS), null).isEmpty())
                empty.add(id.getPath());
        }
        System.out.println("[CC-TEST] loot: " + checked + " blocks checked, no drops: " + empty);
        // Wrapped blocks are never in the world, and the other half of the bridge drops its item.
        empty.removeIf(p -> p.startsWith("wrapped_") || p.equals("kinetic_bridge_destination"));
        if (!empty.isEmpty())
            throw helper.assertionException("blocks that drop nothing: " + empty);
        helper.succeed();
    }

    /**
     * What stops rain and lightning is a block tag since 26.3; up to 26.2 it was every solid block. A
     * block left out of the tag is walked on and collided with as usual, but it rains through it.
     */
    @GameTest(maxTicks = 5)
    public void solidBlocksStopRain(GameTestHelper helper) {
        List<String> missing = new ArrayList<>();
        List<String> extra = new ArrayList<>();
        List<String> mixed = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(CreateConnected.MODID))
                continue;
            var states = block.getStateDefinition().getPossibleStates();
            long solid = states.stream().filter(BlockState::isSolid).count();
            if (solid != 0 && solid != states.size())
                mixed.add(id.getPath() + " " + solid + "/" + states.size());
            boolean tagged = block.defaultBlockState().is(BlockTags.BLOCKS_MOTION_NO_LEAVES);
            if (solid != 0 && !tagged)
                missing.add(id.getPath());
            if (solid == 0 && tagged)
                extra.add(id.getPath());
        }
        System.out.println("[CC-TEST] rain: solid in some states only: " + mixed);

        // On top of whatever is there: the test room has a roof of its own.
        BlockPos roof = helper.getLevel().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, helper.absolutePos(POS));
        helper.getLevel().setBlockAndUpdate(roof, CCBlocks.PARALLEL_GEARBOX.get().defaultBlockState());
        int top = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, roof.getX(), roof.getZ());
        helper.getLevel().removeBlock(roof, false);
        System.out.println("[CC-TEST] rain: lands at " + top + " with a gearbox at " + roof.getY());

        if (!missing.isEmpty() || !extra.isEmpty())
            throw helper.assertionException("blocks_motion_no_leaves: missing " + missing + ", should not be there " + extra);
        if (top != roof.getY() + 1)
            throw helper.assertionException("rain goes through a gearbox at " + roof.getY() + ", down to " + top);
        helper.succeed();
    }

    @GameTest(maxTicks = 5)
    public void recipesAndAdvancementsLoad(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        long recipes = server.getRecipeManager().getRecipes().stream()
                .filter(r -> r.id().identifier().getNamespace().equals(CreateConnected.MODID)).count();
        long advancements = server.getAdvancements().getAllAdvancements().stream()
                .filter(a -> a.id().getNamespace().equals(CreateConnected.MODID)).count();
        System.out.println("[CC-TEST] data: " + recipes + " recipes, " + advancements + " advancements");
        // The committed files whose load conditions hold with every feature on and no compat mod installed.
        if (recipes != 70 || advancements != 72)
            throw helper.assertionException("expected 70 recipes and 72 advancements, loaded %s and %s".formatted(recipes, advancements));
        helper.succeed();
    }

    @GameTest(maxTicks = 5)
    public void verticalGearboxesFaceTheShaftsAround(GameTestHelper helper) {
        for (Item item : new Item[] { CCItems.VERTICAL_BRASS_GEARBOX.get(), CCItems.VERTICAL_PARALLEL_GEARBOX.get(), CCItems.VERTICAL_SIX_WAY_GEARBOX.get() }) {
            for (Axis shaft : new Axis[] { Axis.X, Axis.Z }) {
                BlockPos neighbour = shaft == Axis.X ? POS.west() : POS.north();
                helper.setBlock(POS, net.minecraft.world.level.block.Blocks.AIR);
                helper.setBlock(neighbour, AllBlocks.SHAFT.defaultBlockState().setValue(BlockStateProperties.AXIS, shaft));
                place(helper, new ItemStack(item));
                Axis got = helper.getBlockState(POS).getValue(BlockStateProperties.AXIS);
                if (got == shaft || got == Axis.Y)
                    throw helper.assertionException(POS, "%s next to a shaft on %s was placed on axis %s".formatted(item, shaft, got));
                helper.setBlock(neighbour, net.minecraft.world.level.block.Blocks.AIR);
            }
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 5)
    public void copycatBoxAndCatwalkSetTheirFaces(GameTestHelper helper) {
        place(helper, new ItemStack(CCItems.COPYCAT_BOX.get()));
        BlockState box = helper.getBlockState(POS);
        for (Direction d : Direction.values())
            if (!box.getValue(CopycatBoardBlock.byDirection(d)))
                throw helper.assertionException(POS, "copycat box is missing its face " + d + ": " + box);
        helper.setBlock(POS, net.minecraft.world.level.block.Blocks.AIR);
        place(helper, new ItemStack(CCItems.COPYCAT_CATWALK.get()));
        BlockState catwalk = helper.getBlockState(POS);
        int sides = 0;
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (catwalk.getValue(CopycatBoardBlock.byDirection(d)))
                sides++;
        if (!catwalk.getValue(CopycatBoardBlock.DOWN) || catwalk.getValue(CopycatBoardBlock.UP) || sides != 2)
            throw helper.assertionException(POS, "wrong catwalk faces: " + catwalk);
        helper.succeed();
    }

    /** A silo or vessel picked with its data must not come back believing it belongs to the old multiblock. */
    @GameTest(maxTicks = 5)
    public void placedMultiblocksForgetTheirOldController(GameTestHelper helper) {
        for (var block : List.of(CCBlocks.ITEM_SILO.get(), CCBlocks.FLUID_VESSEL.get())) {
            helper.setBlock(POS, block);
            BlockEntity original = helper.getLevel().getBlockEntity(helper.absolutePos(POS));
            CompoundTag tag = original.saveWithoutMetadata(helper.getLevel().registryAccess());
            for (String key : new String[] { "Length", "Height", "Size" })
                tag.putInt(key, 3);
            helper.setBlock(POS, net.minecraft.world.level.block.Blocks.AIR);
            ItemStack stack = new ItemStack(block);
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(original.getType(), tag));
            place(helper, stack);
            CompoundTag placed = helper.getLevel().getBlockEntity(helper.absolutePos(POS)).saveWithoutMetadata(helper.getLevel().registryAccess());
            for (String key : new String[] { "Length", "Height", "Size" })
                if (placed.getIntOr(key, 1) == 3)
                    throw helper.assertionException(POS, block + " kept " + key + "=3 from the item: " + placed);
            helper.setBlock(POS, net.minecraft.world.level.block.Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 5)
    public void chargedBatteryIsPlacedFull(GameTestHelper helper) {
        place(helper, new ItemStack(CCItems.CHARGED_KINETIC_BATTERY.get()));
        var battery = helper.getBlockEntity(POS, KineticBatteryBlockEntity.class);
        if (battery.getBatteryLevel() < KineticBatteryBlockEntity.getMaxBatteryLevel())
            throw helper.assertionException(POS, "charged battery placed with " + battery.getBatteryLevel());
        helper.succeed();
    }

    @GameTest(maxTicks = 5)
    public void dashboardTextSurvivesSaving(GameTestHelper helper) {
        helper.setBlock(POS, CCBlocks.DASHBOARD.get());
        var dashboard = helper.getBlockEntity(POS, DashboardBlockEntity.class);
        dashboard.setLine(1, Component.literal("hello"));
        CompoundTag tag = dashboard.saveWithFullMetadata(helper.getLevel().registryAccess());
        var loaded = (DashboardBlockEntity) BlockEntity.loadStatic(dashboard.getBlockPos(), dashboard.getBlockState(), tag, helper.getLevel().registryAccess());
        String line = loaded.getText().getMessages(false).get(1).getString();
        if (!line.equals("hello"))
            throw helper.assertionException(POS, "dashboard text came back as '" + line + "' from " + tag);
        dashboard.clearText();
        if (dashboard.getText().hasMessage(false))
            throw helper.assertionException(POS, "clearText left text behind");
        helper.succeed();
    }

    /** Opening a 26.2 world: the block states our block entities store must come out in the 26.3 format. */
    @GameTest(maxTicks = 5)
    public void blockStatesInOldWorldsAreConverted(GameTestHelper helper) {
        for (String[] c : new String[][] { { "create:copycat", "Material" }, { "create_connected:shear_pin", "Bracket" } }) {
            CompoundTag state = new CompoundTag();
            state.putString("Name", "create:wooden_bracket");
            CompoundTag properties = new CompoundTag();
            properties.putString("type", "cog");
            state.put("Properties", properties);
            CompoundTag old = new CompoundTag();
            old.putString("id", c[0]);
            old.putInt("x", 7);
            old.put(c[1], state);
            CompoundTag fixed = upgrade(old);
            BlockState read = fixed.read(c[1], BlockState.CODEC).orElse(null);
            if (read == null || !read.is(AllBlocks.WOODEN_BRACKET) || !read.toString().contains("type=cog") || fixed.getIntOr("x", 0) != 7)
                throw helper.assertionException("%s was upgraded to %s".formatted(old, fixed));
        }
        CompoundTag bare = new CompoundTag();
        bare.putString("id", "create_connected:shear_pin");
        bare.putFloat("Speed", 16);
        if (!upgrade(bare).equals(bare))
            throw helper.assertionException("a shear pin without a bracket was changed: " + upgrade(bare));
        helper.succeed();
    }

    private static CompoundTag upgrade(CompoundTag blockEntity) {
        return (CompoundTag) DataFixers.getDataFixer().update(References.BLOCK_ENTITY, new Dynamic<>(NbtOps.INSTANCE, blockEntity.copy()),
                DATA_VERSION_26_2, SharedConstants.getCurrentVersion().dataVersion().version()).getValue();
    }

    /** Through BlockItem.place, the way a dispenser would: there is no player in the context. */
    private static void place(GameTestHelper helper, ItemStack stack) {
        var result = ((BlockItem) stack.getItem()).place(new DirectionalPlaceContext(
                helper.getLevel(), helper.absolutePos(POS), Direction.DOWN, stack, Direction.UP));
        if (!result.consumesAction())
            throw helper.assertionException(POS, stack + " could not be placed: " + result);
    }
}
