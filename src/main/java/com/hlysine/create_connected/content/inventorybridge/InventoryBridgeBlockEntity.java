package com.hlysine.create_connected.content.inventorybridge;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import com.hlysine.create_connected.registries.CCBlockEntityTypes;
import com.hlysine.create_connected.CreateConnected;
import com.hlysine.create_connected.content.inventoryaccessport.WrappedItemHandler;
import com.zurrtum.create.api.packager.InventoryIdentifier;
import com.zurrtum.create.content.logistics.packager.IdentifiedInventory;
import com.zurrtum.create.foundation.blockEntity.SmartBlockEntity;
import com.zurrtum.create.api.behaviour.BlockEntityBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.filtering.ServerFilteringBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.filtering.ServerSidedFilteringBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.CapManipulationBehaviourBase;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.InvManipulationBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.VersionedInventory;
import com.zurrtum.create.foundation.item.ItemHelper;
import com.zurrtum.create.catnip.math.BlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import com.zurrtum.create.infrastructure.items.ItemInventory;
import net.minecraft.world.Container;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

import static com.hlysine.create_connected.content.inventorybridge.InventoryBridgeBlock.ATTACHED_NEGATIVE;
import static com.hlysine.create_connected.content.inventorybridge.InventoryBridgeBlock.ATTACHED_POSITIVE;

public class InventoryBridgeBlockEntity extends SmartBlockEntity {
    protected ItemInventory itemCapability;
    private InvManipulationBehaviour negativeInventory;
    private InvManipulationBehaviour positiveInventory;

    // FilteringBehaviour is a client/server pair now: the filter itself lives on the server half,
    // the value box on the client one (registered in CCBlockEntityBehaviours).
    ServerSidedFilteringBehaviour filters;
    public ServerFilteringBehaviour negativeFilter;
    public ServerFilteringBehaviour positiveFilter;

    private boolean powered;

    // See InventoryAccessPortBlockEntity: cached until updateConnectedInventory (upstream #294).
    private Container cachedNegativeHandler;
    private Container cachedPositiveHandler;
    private boolean negativeHandlerDirty = true;
    private boolean positiveHandlerDirty = true;
    private boolean capabilityDirty = true;

    public InventoryBridgeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);

        itemCapability = null;
        powered = false;
    }

    @Override
    public void initialize() {
        super.initialize();
        updateConnectedInventory();
    }

    /**
     * The combined inventory this bridge exposes.
     * <p>
     * NeoForge registered this through {@code RegisterCapabilitiesEvent} against
     * {@code Capabilities.ItemHandler.BLOCK}. Create Fly has no capability system: a block exposes
     * an inventory by implementing {@code ItemInventoryProvider}, which is vanilla's
     * {@code WorldlyContainerHolder} underneath. So the wiring lives on
     * {@link InventoryBridgeBlock} now and this just hands over the handler.
     */
    public ItemInventory getItemInventory() {
        if (itemCapability == null || capabilityDirty)
            refreshCapability();
        return itemCapability;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour<?>> behaviours) {
        CapManipulationBehaviourBase.InterfaceProvider towardBlockFacing1 =
                (w, p, s) -> new BlockFace(p, InventoryBridgeBlock.getNegativeTarget(s));
        CapManipulationBehaviourBase.InterfaceProvider towardBlockFacing2 =
                (w, p, s) -> new BlockFace(p, InventoryBridgeBlock.getPositiveTarget(s));
        behaviours.add(negativeInventory = new InvManipulationBehaviour(this, towardBlockFacing1));
        behaviours.add(positiveInventory = new InvManipulationBehaviour(this, towardBlockFacing2));
        behaviours.add(filters = new ServerSidedFilteringBehaviour(
                this,
                (facing, filter) -> {
                    if (facing.getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
                        negativeFilter = filter;
                    } else {
                        positiveFilter = filter;
                    }
                    return filter;
                },
                facing -> facing.getAxis() == getBlockState().getValue(InventoryBridgeBlock.AXIS)
        ));
    }

    public boolean isAttachedNegative() {
        return !powered && negativeInventory.hasInventory() && !(negativeInventory.getInventory() instanceof WrappedItemHandler);
    }

    public boolean isAttachedPositive() {
        return !powered && positiveInventory.hasInventory() && !(positiveInventory.getInventory() instanceof WrappedItemHandler);
    }

    public @Nullable BlockState getNegativeAttachedBlock() {
        if (!isAttachedNegative()) return null;
        return level.getBlockState(negativeInventory.getTarget().getConnectedPos());
    }

    public @Nullable BlockState getPositiveAttachedBlock() {
        if (!isAttachedPositive()) return null;
        return level.getBlockState(positiveInventory.getTarget().getConnectedPos());
    }

    public void updateConnectedInventory() {
        negativeInventory.findNewCapability();
        positiveInventory.findNewCapability();
        negativeHandlerDirty = true;
        positiveHandlerDirty = true;
        capabilityDirty = true;
        boolean previouslyPowered = powered;
        powered = level.hasNeighborSignal(worldPosition);
        if (powered != previouslyPowered) {
            notifyUpdate();
        }
        boolean attachedNegative = isAttachedNegative();
        boolean attachedPositive = isAttachedPositive();
        if (attachedNegative != getBlockState().getValue(ATTACHED_NEGATIVE) || attachedPositive != getBlockState().getValue(ATTACHED_POSITIVE)) {
            BlockState state = getBlockState()
                    .setValue(ATTACHED_NEGATIVE, attachedNegative)
                    .setValue(ATTACHED_POSITIVE, attachedPositive);
            level.setBlockAndUpdate(worldPosition, state);
        }
    }

    @Nullable
    public InventoryIdentifier getInventoryId() {
        // best we can do is identify as one of the two connected inventory
        // not currently possible to completely dedupe inventory contents in stock networks
        IdentifiedInventory inv = negativeInventory.getIdentifiedInventory();
        return inv == null ? null : inv.identifier();
    }

    @Override
    protected void read(ValueInput tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        powered = tag.getBooleanOr("Powered", false);
    }

    @Override
    protected void write(ValueOutput tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        tag.putBoolean("Powered", powered);
    }

    // InvManipulationBehaviour hands back a vanilla Container -- Create Fly's ItemInventory is a
    // Container subinterface, and a neighbour need not be one, so these stay at the wider type.
    private Container getNegativeHandler() {
        if (powered) return null;
        if (negativeHandlerDirty) {
            Container handler = negativeInventory.getInventory();
            // Guard against bridging a bridge or a port, which would recurse across a chain of them.
            cachedNegativeHandler = handler instanceof WrappedItemHandler ? null : handler;
            negativeHandlerDirty = false;
        }
        return cachedNegativeHandler;
    }

    private Container getPositiveHandler() {
        if (powered) return null;
        if (positiveHandlerDirty) {
            Container handler = positiveInventory.getInventory();
            cachedPositiveHandler = handler instanceof WrappedItemHandler ? null : handler;
            positiveHandlerDirty = false;
        }
        return cachedPositiveHandler;
    }

    /**
     * Upstream 1.3.4 (#321): between two versioned inventories (two item vaults) the bridge is
     * versioned too -- the sum of both versions, and an id made from both -- so Create's trackers
     * can skip a rescan while neither side has changed. With anything else on either side it
     * claims no version. See InventoryAccessPortBlockEntity.refreshCapability.
     */
    private void refreshCapability() {
        capabilityDirty = false;
        boolean versioned = getNegativeHandler() instanceof VersionedInventory
                && getPositiveHandler() instanceof VersionedInventory;
        if (itemCapability != null && (itemCapability instanceof VersionedInventory) == versioned)
            return;
        itemCapability = versioned ? new VersionedInventoryBridgeHandler() : new InventoryBridgeHandler();
        ItemHelper.invalidateInventoryCache(worldPosition);
    }

    private final class VersionedInventoryBridgeHandler extends InventoryBridgeHandler implements VersionedInventory {
        /** As in InventoryAccessPortBlockEntity: never repeats, and starts below the tracker's -1. */
        private int unversioned = -1;

        @Override
        public int getVersion() {
            if (getNegativeHandler() instanceof VersionedInventory negative
                    && getPositiveHandler() instanceof VersionedInventory positive)
                return negative.getVersion() + positive.getVersion();
            return --unversioned;
        }

        @Override
        public int getId() {
            if (getNegativeHandler() instanceof VersionedInventory negative
                    && getPositiveHandler() instanceof VersionedInventory positive)
                return -negative.getId() - positive.getId();
            return -1;
        }
    }

    /**
     * Exposes the two neighbouring inventories as one, applying the directional filters.
     * <p>
     * Upstream's Forge handler. It is still a {@link WrappedItemHandler} (an {@link ItemInventory}), the mark that
     * keeps ports and bridges from treating each other as real inventories. {@code ItemInventory} extends vanilla
     * {@link net.minecraft.world.Container} instead, which has no insert/extract pair and no
     * {@code simulate} flag -- so the old {@code insertItem}/{@code extractItem} split into a check
     * ({@link #canPlaceItem}) and a write ({@link #setItem}).
     * <p>
     * That also removes duplication: the old code repeated the same filter decision in four
     * methods because Forge's extract read the backing slots directly. Extraction now runs through
     * {@link #getItem} via {@code ItemInventory}'s default {@code removeItem}, so filtering once in
     * {@code getItem} covers reads and extraction alike.
     */
    private class InventoryBridgeHandler implements WrappedItemHandler {

        // Upstream (#294) swapped this for one static flag shared by every instance. Kept as a
        // ThreadLocal here: in singleplayer the client and the integrated server are separate
        // threads, and a shared flag held by one would make the other's setItem a silent no-op.
        private final ThreadLocal<Boolean> recursionGuard = ThreadLocal.withInitial(() -> false);

        private <T> T preventRecursion(Supplier<T> value, T defaultValue) {
            if (recursionGuard.get()) return defaultValue;
            recursionGuard.set(true);
            try {
                return value.get();
            } finally {
                recursionGuard.set(false);
            }
        }

        /**
         * Whether {@code stack} may pass through {@code slot}.
         * <p>
         * {@code size1} is the negative handler's size, or -1 when only one side is attached; a
         * slot below it belongs to the negative side. An empty filter means "accept anything",
         * which is why a stack matching both filters is rejected on the side whose filter is empty
         * -- the explicitly configured side gets it.
         */
        private boolean passes(int slot, ItemStack stack, int size1, boolean hasNegative, boolean hasPositive) {
            boolean negative = negativeFilter.test(stack);
            boolean positive = positiveFilter.test(stack);
            boolean negativeEmpty = negativeFilter.getFilter().isEmpty();
            boolean positiveEmpty = positiveFilter.getFilter().isEmpty();

            if (!hasNegative && !hasPositive) return false;

            if (!hasNegative) {
                if (!positive) return false;
                return !(negative && !negativeEmpty && positiveEmpty);
            }
            if (!hasPositive) {
                if (!negative) return false;
                return !(positive && !positiveEmpty && negativeEmpty);
            }

            if (!negative && !positive) return false;
            if (negative && !positive && slot >= size1) return false;
            if (positive && !negative && slot < size1) return false;
            if (!negativeEmpty || !positiveEmpty) {
                if (slot >= size1 && negative && positiveEmpty) return false;
                if (slot < size1 && positive && negativeEmpty) return false;
            }
            return true;
        }

        @Override
        public int getContainerSize() {
            return preventRecursion(() -> {
                Container negative = getNegativeHandler();
                Container positive = getPositiveHandler();
                if (negative == null && positive == null) return 0;
                if (negative == null) return positive.getContainerSize();
                if (positive == null) return negative.getContainerSize();
                return negative.getContainerSize() + positive.getContainerSize();
            }, 0);
        }

        @Override
        public ItemStack getItem(int slot) {
            return preventRecursion(() -> {
                Container negative = getNegativeHandler();
                Container positive = getPositiveHandler();
                if (negative == null && positive == null) return ItemStack.EMPTY;

                int size1 = negative == null ? -1 : negative.getContainerSize();
                ItemStack stack = negative == null ? positive.getItem(slot)
                        : positive == null || slot < size1 ? negative.getItem(slot)
                        : positive.getItem(slot - size1);

                return passes(slot, stack, size1, negative != null, positive != null)
                        ? stack
                        : ItemStack.EMPTY;
            }, ItemStack.EMPTY);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            preventRecursion(() -> {
                Container negative = getNegativeHandler();
                Container positive = getPositiveHandler();
                if (negative == null && positive == null) return null;

                int size1 = negative == null ? -1 : negative.getContainerSize();
                if (!stack.isEmpty() && !passes(slot, stack, size1, negative != null, positive != null)) return null;

                if (negative == null) positive.setItem(slot, stack);
                else if (positive == null || slot < size1) negative.setItem(slot, stack);
                else positive.setItem(slot - size1, stack);
                return null;
            }, null);
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return preventRecursion(() -> {
                Container negative = getNegativeHandler();
                Container positive = getPositiveHandler();
                if (negative == null && positive == null) return false;

                int size1 = negative == null ? -1 : negative.getContainerSize();
                if (!passes(slot, stack, size1, negative != null, positive != null)) return false;

                if (negative == null) return positive.canPlaceItem(slot, stack);
                if (positive == null || slot < size1) return negative.canPlaceItem(slot, stack);
                return positive.canPlaceItem(slot - size1, stack);
            }, false);
        }

        @Override
        public int getMaxStackSize() {
            return preventRecursion(() -> {
                Container negative = getNegativeHandler();
                if (negative != null) return negative.getMaxStackSize();
                Container positive = getPositiveHandler();
                return positive != null ? positive.getMaxStackSize() : 0;
            }, 0);
        }

        /**
         * Create Fly's {@code Container} insert and extract change stacks in place and then call
         * this, so it has to reach both sides: for an item vault it is what marks the blocks for
         * saving, updates comparators and moves the version. It used to mark only the bridge.
         */
        @Override
        public void setChanged() {
            preventRecursion(() -> {
                Container negative = getNegativeHandler();
                Container positive = getPositiveHandler();
                if (negative != null) negative.setChanged();
                if (positive != null) positive.setChanged();
                return null;
            }, null);
        }
    }
}
