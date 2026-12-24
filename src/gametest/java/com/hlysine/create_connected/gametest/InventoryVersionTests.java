package com.hlysine.create_connected.gametest;

import com.hlysine.create_connected.registries.CCBlocks;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.VersionedInventory;
import com.zurrtum.create.foundation.item.ItemHelper;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Upstream 1.3.4 (#321): an Inventory Access Port facing an item vault must be a
 * {@link VersionedInventory} carrying the vault's id and version, so Create's packagers and stock
 * links can skip rescanning it; facing anything else it must claim no version. Same for the
 * Inventory Bridge between two vaults.
 */
public class InventoryVersionTests {
    private static final BlockPos LEFT = new BlockPos(1, 1, 2);
    private static final BlockPos MIDDLE = new BlockPos(2, 1, 2);
    private static final BlockPos RIGHT = new BlockPos(3, 1, 2);

    @GameTest(maxTicks = 60)
    public void portFacingVaultIsVersioned(GameTestHelper helper) {
        placeVault(helper, LEFT);
        place(helper, MIDDLE, CCBlocks.INVENTORY_ACCESS_PORT.get(), Direction.WEST);
        helper.runAfterDelay(5, () -> {
            Container vault = inventory(helper, LEFT);
            Container port = inventory(helper, MIDDLE);
            if (!(vault instanceof VersionedInventory v))
                throw helper.assertionException(LEFT, "the vault itself is not versioned: " + vault);
            if (!(port instanceof VersionedInventory p))
                throw helper.assertionException(MIDDLE, "port facing a vault is not versioned: " + port);
            if (p.getId() != v.getId() || p.getVersion() != v.getVersion())
                throw helper.assertionException(MIDDLE, "port id/version %s/%s, vault %s/%s".formatted(p.getId(), p.getVersion(), v.getId(), v.getVersion()));

            // Inserted the way Create inserts: Container.insert, which changes stacks in place and
            // then calls setChanged -- the call that marks the vault for saving and moves its version.
            int before = p.getVersion();
            port.insert(new ItemStack(Items.COBBLESTONE, 3), Direction.UP);
            if (!vault.getItem(0).is(Items.COBBLESTONE))
                throw helper.assertionException(LEFT, "the item did not reach the vault: " + vault.getItem(0));
            if (p.getVersion() == before || v.getVersion() == before)
                throw helper.assertionException(MIDDLE, "inserting through the port did not move the version (port %s, vault %s, before %s)"
                        .formatted(p.getVersion(), v.getVersion(), before));
            int second = v.getVersion();
            port.insert(new ItemStack(Items.COBBLESTONE, 2), Direction.UP);
            if (v.getVersion() == second)
                throw helper.assertionException(LEFT, "topping up an existing stack through the port did not move the vault's version");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public void portFacingChestIsNotVersioned(GameTestHelper helper) {
        helper.setBlock(LEFT, Blocks.CHEST);
        place(helper, MIDDLE, CCBlocks.INVENTORY_ACCESS_PORT.get(), Direction.WEST);
        helper.runAfterDelay(5, () -> {
            Container port = inventory(helper, MIDDLE);
            if (port == null)
                throw helper.assertionException(MIDDLE, "port exposes no inventory");
            if (!helper.getBlockState(MIDDLE).getValue(com.hlysine.create_connected.content.inventoryaccessport.InventoryAccessPortBlock.ATTACHED))
                throw helper.assertionException(MIDDLE, "port is not attached to the chest: " + helper.getBlockState(MIDDLE)
                        + ", chest inventory class " + inventory(helper, LEFT).getClass().getName());
            if (port instanceof VersionedInventory)
                throw helper.assertionException(MIDDLE, "port facing a chest claims a version");
            port.insert(new ItemStack(Items.COBBLESTONE), Direction.UP);
            if (!inventory(helper, LEFT).getItem(0).is(Items.COBBLESTONE))
                throw helper.assertionException(LEFT, "the item did not reach the chest (chest inventory class "
                        + inventory(helper, LEFT).getClass().getName() + ", port size " + port.getContainerSize() + ")");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public void bridgeBetweenVaultsIsVersioned(GameTestHelper helper) {
        placeVault(helper, LEFT);
        placeVault(helper, RIGHT);
        place(helper, MIDDLE, CCBlocks.INVENTORY_BRIDGE.get(), Direction.WEST);
        helper.runAfterDelay(5, () -> {
            Container bridge = inventory(helper, MIDDLE);
            if (!(bridge instanceof VersionedInventory b))
                throw helper.assertionException(MIDDLE, "bridge between two vaults is not versioned: " + bridge);
            int before = b.getVersion();
            if (b.getVersion() != before)
                throw helper.assertionException(MIDDLE, "the version moves without any change");
            bridge.insert(new ItemStack(Items.COBBLESTONE), Direction.UP);
            if (b.getVersion() == before)
                throw helper.assertionException(MIDDLE, "inserting through the bridge did not move the version");
            helper.succeed();
        });
    }

    private static void placeVault(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, AllBlocks.ITEM_VAULT.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.Z));
    }

    /** As a player would, looking {@code towards}, so the block picks its facing from its neighbours. */
    private static void place(GameTestHelper helper, BlockPos pos, Block block, Direction towards) {
        DirectionalPlaceContext context = new DirectionalPlaceContext(
                helper.getLevel(), helper.absolutePos(pos), towards, new ItemStack(block), towards.getOpposite());
        helper.setBlock(pos, block.getStateForPlacement(context));
    }

    private static Container inventory(GameTestHelper helper, BlockPos pos) {
        return ItemHelper.getInventory(helper.getLevel(), helper.absolutePos(pos), null);
    }
}
