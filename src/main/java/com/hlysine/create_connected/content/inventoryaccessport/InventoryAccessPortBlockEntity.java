package com.hlysine.create_connected.content.inventoryaccessport;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import com.zurrtum.create.foundation.item.ItemHelper;
import com.hlysine.create_connected.registries.CCBlockEntityTypes;
import com.hlysine.create_connected.CreateConnected;
import com.zurrtum.create.api.packager.InventoryIdentifier;
import com.zurrtum.create.content.logistics.packager.IdentifiedInventory;
import com.zurrtum.create.content.redstone.DirectedDirectionalBlock;
import com.zurrtum.create.foundation.blockEntity.SmartBlockEntity;
import com.zurrtum.create.api.behaviour.BlockEntityBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.CapManipulationBehaviourBase;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.InvManipulationBehaviour;
import com.zurrtum.create.foundation.blockEntity.behaviour.inventory.VersionedInventory;
import com.zurrtum.create.catnip.math.BlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import com.zurrtum.create.infrastructure.items.ItemInventory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

import static com.hlysine.create_connected.content.inventoryaccessport.InventoryAccessPortBlock.ATTACHED;

public class InventoryAccessPortBlockEntity extends SmartBlockEntity {
    protected ItemInventory itemCapability;
    private InvManipulationBehaviour observedInventory;
    private boolean powered;

    // Resolving the neighbour on every slot access was the cost behind upstream #294; it only
    // changes when updateConnectedInventory runs, so that is what marks it dirty.
    private Container cachedHandler;
    private boolean handlerDirty = true;
    private boolean capabilityDirty = true;

    public InventoryAccessPortBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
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
     * Exposed through {@code ItemInventoryProvider} on the block. Rebuilt when the target changes,
     * because whether the port is a {@link VersionedInventory} depends on what it faces.
     */
    public ItemInventory getItemInventory() {
        if (itemCapability == null || capabilityDirty)
            refreshCapability();
        return itemCapability;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour<?>> behaviours) {
        CapManipulationBehaviourBase.InterfaceProvider towardBlockFacing =
                (w, p, s) -> new BlockFace(p, DirectedDirectionalBlock.getTargetDirection(s));
        behaviours.add(observedInventory = new InvManipulationBehaviour(this, towardBlockFacing));
    }

    public boolean isAttached() {
        return !powered && observedInventory.hasInventory() && !(observedInventory.getInventory() instanceof WrappedItemHandler);
    }

    public @Nullable BlockState getAttachedBlock() {
        if (!isAttached()) return null;
        return level.getBlockState(observedInventory.getTarget().getConnectedPos());
    }

    public void updateConnectedInventory() {
        observedInventory.findNewCapability();
        handlerDirty = true;
        capabilityDirty = true;
        boolean previouslyPowered = powered;
        assert level != null;
        powered = level.hasNeighborSignal(worldPosition);
        if (powered != previouslyPowered) {
            notifyUpdate();
        }
        if (isAttached() != getBlockState().getValue(ATTACHED)) {
            BlockState state = getBlockState().cycle(ATTACHED);
            level.setBlockAndUpdate(worldPosition, state);
        }
    }

    /**
     * The inventory this port forwards, so Create's stock network treats the port and the
     * inventory as one and does not count its contents twice (upstream 93504609, fixes #305).
     */
    @Nullable
    public InventoryIdentifier getInventoryId() {
        IdentifiedInventory inv = observedInventory.getIdentifiedInventory();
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

    private Container getConnectedItemHandler() {
        if (powered) return null;
        if (handlerDirty) {
            // Any Container: the handler below forwards only Container methods. This used to require
            // an ItemInventory, which left a port facing a vanilla chest or barrel with 0 slots.
            Container handler = observedInventory.getInventory();
            cachedHandler = handler instanceof WrappedItemHandler ? null : handler;
            handlerDirty = false;
        }
        return cachedHandler;
    }

    /**
     * Upstream 1.3.4 (#321): facing a versioned inventory (an item vault), the port is versioned
     * too, passing the vault's id and version through. Packagers, stock links and the like then
     * skip a rescan while the version has not moved, as they do for the vault itself; behind a
     * plain wrapper they rescanned every time. The class is picked per target, so a port facing
     * anything else does not claim a version it cannot keep.
     */
    private void refreshCapability() {
        capabilityDirty = false;
        boolean versioned = getConnectedItemHandler() instanceof VersionedInventory;
        if (itemCapability != null && (itemCapability instanceof VersionedInventory) == versioned)
            return;
        itemCapability = versioned ? new VersionedInventoryAccessHandler() : new InventoryAccessHandler();
        ItemHelper.invalidateInventoryCache(worldPosition);
    }

    private final class VersionedInventoryAccessHandler extends InventoryAccessHandler implements VersionedInventory {
        /**
         * Returned while the target is not versioned (between a change and the rebuild): never repeats,
         * and starts below -1, the "nothing ignored" value VersionedInventoryTrackerBehaviour resets to.
         */
        private int unversioned = -1;

        @Override
        public int getVersion() {
            return getConnectedItemHandler() instanceof VersionedInventory target ? target.getVersion() : --unversioned;
        }

        @Override
        public int getId() {
            return getConnectedItemHandler() instanceof VersionedInventory target ? target.getId() : -1;
        }
    }

    /**
     * Forwards a neighbour's inventory through the port.
     * <p>
     * Under Forge this delegated {@code IItemHandler}: getSlots, getStackInSlot, insertItem,
     * extractItem, getSlotLimit, isItemValid. Create Fly's {@link ItemInventory} is vanilla's
     * {@code Container} underneath, which has no notion of a simulated insert or extract, so there
     * is nothing to forward for those -- {@code removeItem} and the rest come from ItemInventory's
     * own defaults, built on the four primitives below.
     * <p>
     * The recursion guard is the point of the class: two ports facing each other would otherwise
     * call into one another forever.
     */
    private class InventoryAccessHandler implements WrappedItemHandler {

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

        @Override
        public int getContainerSize() {
            return preventRecursion(() -> {
                Container handler = getConnectedItemHandler();
                return handler == null ? 0 : handler.getContainerSize();
            }, 0);
        }

        @Override
        public @NotNull ItemStack getItem(int slot) {
            return preventRecursion(() -> {
                Container handler = getConnectedItemHandler();
                return handler == null ? ItemStack.EMPTY : handler.getItem(slot);
            }, ItemStack.EMPTY);
        }

        @Override
        public void setItem(int slot, @NotNull ItemStack stack) {
            preventRecursion(() -> {
                Container handler = getConnectedItemHandler();
                if (handler != null)
                    handler.setItem(slot, stack);
                return null;
            }, null);
        }

        /**
         * Create Fly's {@code Container} insert and extract change stacks in place and then call
         * this. It has to reach the target: for an item vault it is what marks the blocks for saving,
         * updates comparators and moves the version. ItemInventory's default does nothing.
         */
        @Override
        public void setChanged() {
            preventRecursion(() -> {
                Container handler = getConnectedItemHandler();
                if (handler != null)
                    handler.setChanged();
                return null;
            }, null);
        }

        @Override
        public int getMaxStackSize() {
            return preventRecursion(() -> {
                Container handler = getConnectedItemHandler();
                return handler == null ? 0 : handler.getMaxStackSize();
            }, 0);
        }

        @Override
        public boolean canPlaceItem(int slot, @NotNull ItemStack stack) {
            return preventRecursion(() -> {
                Container handler = getConnectedItemHandler();
                return handler != null && handler.canPlaceItem(slot, stack);
            }, false);
        }
    }
}