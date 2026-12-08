package org.ae2bc.part;

import appeng.api.behaviors.GenericInternalInventory;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.storage.MEStorage;
import appeng.capabilities.Capabilities;
import appeng.helpers.externalstorage.GenericStackFluidStorage;
import appeng.helpers.externalstorage.GenericStackItemStorage;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/* 部件持有能力句柄，移除时失效，重新安装后按需创建新句柄。 */
public final class Pp2mpPartCapabilities {
    private final @Nullable Supplier<? extends ICraftingMachine> machineSource;
    private final @Nullable Supplier<? extends MEStorage> storageSource;
    private final @Nullable Supplier<? extends GenericInternalInventory> inventorySource;
    private LazyOptional<ICraftingMachine> machine = LazyOptional.empty();
    private LazyOptional<MEStorage> storage = LazyOptional.empty();
    private LazyOptional<GenericInternalInventory> inventory = LazyOptional.empty();
    private LazyOptional<IItemHandler> items = LazyOptional.empty();
    private LazyOptional<IFluidHandler> fluids = LazyOptional.empty();
    private boolean initialized;

    private Pp2mpPartCapabilities(@Nullable Supplier<? extends ICraftingMachine> machineSource,
                                  @Nullable Supplier<? extends MEStorage> storageSource,
                                  @Nullable Supplier<? extends GenericInternalInventory> inventorySource) {
        this.machineSource = machineSource;
        this.storageSource = storageSource;
        this.inventorySource = inventorySource;
    }

    public static Pp2mpPartCapabilities forMachine(ICraftingMachine machine) {
        return new Pp2mpPartCapabilities(() -> machine, null, null);
    }

    public static <T extends MEStorage & GenericInternalInventory> Pp2mpPartCapabilities forInventory(Supplier<T> source) {
        return new Pp2mpPartCapabilities(null, source, source);
    }

    /* 同一安装周期复用包装器，避免每次查询都注册新的能力监听。 */
    public <T> LazyOptional<T> get(Capability<T> capability) {
        if (!this.initialized) {
            this.initialized = true;
            if (this.machineSource != null) {
                this.machine = LazyOptional.of(this.machineSource::get);
            }
            if (this.storageSource != null && this.inventorySource != null) {
                this.storage = LazyOptional.of(this.storageSource::get);
                this.inventory = LazyOptional.of(this.inventorySource::get);
                this.items = LazyOptional.of(() -> new GenericStackItemStorage(this.inventorySource.get()));
                this.fluids = LazyOptional.of(() -> new GenericStackFluidStorage(this.inventorySource.get()));
            }
        }
        if (capability == Capabilities.CRAFTING_MACHINE) {
            return Capabilities.CRAFTING_MACHINE.orEmpty(capability, this.machine);
        }
        if (capability == Capabilities.STORAGE) {
            return Capabilities.STORAGE.orEmpty(capability, this.storage);
        }
        if (capability == Capabilities.GENERIC_INTERNAL_INV) {
            return Capabilities.GENERIC_INTERNAL_INV.orEmpty(capability, this.inventory);
        }
        if (capability == ForgeCapabilities.ITEM_HANDLER) {
            return ForgeCapabilities.ITEM_HANDLER.orEmpty(capability, this.items);
        }
        return ForgeCapabilities.FLUID_HANDLER.orEmpty(capability, this.fluids);
    }

    public void invalidate() {
        this.initialized = false;
        this.machine.invalidate();
        this.storage.invalidate();
        this.inventory.invalidate();
        this.items.invalidate();
        this.fluids.invalidate();
        this.machine = LazyOptional.empty();
        this.storage = LazyOptional.empty();
        this.inventory = LazyOptional.empty();
        this.items = LazyOptional.empty();
        this.fluids = LazyOptional.empty();
    }
}
