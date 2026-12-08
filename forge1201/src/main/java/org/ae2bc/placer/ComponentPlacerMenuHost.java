package org.ae2bc.placer;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.implementations.blockentities.IWirelessAccessPoint;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.core.AEConfig;
import appeng.core.localization.PlayerMessages;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.me.helpers.PlayerSource;
import appeng.me.storage.NullInventory;
import appeng.menu.ISubMenu;
import appeng.util.ConfigInventory;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;
import appeng.util.inv.SupplierInternalInventory;
import appeng.util.inv.filter.IAEItemFilter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.registry.component.ComponentPlacerRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

public final class ComponentPlacerMenuHost extends WirelessTerminalMenuHost {
    private final SupplierInternalInventory materials;
    private final SupplierInternalInventory cableMarker;
    private final SupplierInternalInventory partMarker;
    private @Nullable IWirelessAccessPoint accessPoint;
    private double distance = Double.MAX_VALUE;
    private int remainingEnergyTicks;
    private LinkStatus linkStatus = new LinkStatus(false, null);

    public ComponentPlacerMenuHost(
            Player player, int slot, ItemStack stack, BiConsumer<Player, ISubMenu> returnToMainMenu
    ) {
        super(player, slot, stack, returnToMainMenu);
        MaterialsBinding materialsBinding = new MaterialsBinding(stack);
        this.materials = new SupplierInternalInventory(materialsBinding::inventory);
        this.cableMarker = new SupplierInternalInventory(() -> ComponentPlacerMenuHost.createMarkerInventory(
                this.getItemStack(), ComponentPlacerRegistry.CABLE,
                key -> ComponentPlacerItem.isUsableCable(key.toStack())
        ));
        this.partMarker = new SupplierInternalInventory(() -> ComponentPlacerMenuHost.createMarkerInventory(
                this.getItemStack(), ComponentPlacerRegistry.PART,
                key -> ComponentPlacerItem.isUsablePart(key.toStack())
        ));
        this.rangeCheck();
        this.updateLinkStatus();
    }

    private static InternalInventory createMarkerInventory(ItemStack stack, String key, Predicate<AEItemKey> filter) {
        ConfigInventory[] inventoryReference = new ConfigInventory[1];
        ConfigInventory inventory = ConfigInventory.configTypes(
                value -> value instanceof AEItemKey itemKey && filter.test(itemKey), 1, () -> {
                    GenericStack marker = inventoryReference[0].getStack(0);
                    ItemStackData.setGenericStack(stack, key, marker == null ? null : new GenericStack(marker.what(), 0));
                });
        inventoryReference[0] = inventory;
        GenericStack marker = ItemStackData.getGenericStack(stack, key);
        if (marker != null && inventory.isAllowed(marker.what())) {
            inventory.setStack(0, new GenericStack(marker.what(), 0));
        }
        return inventory.createMenuWrapper();
    }

    public InternalInventory getMaterials() {
        return this.materials;
    }

    public ComponentPlacerItem getItem() {
        return (ComponentPlacerItem) this.getItemStack().getItem();
    }

    public InternalInventory getCableMarker() {
        return this.cableMarker;
    }

    public InternalInventory getPartMarker() {
        return this.partMarker;
    }

    public LinkStatus getLinkStatus() {
        return this.linkStatus;
    }

    /* 断网时保留本地材料界面；每次广播按当前绑定和电量重新计算网络状态。 */
    @Override
    public boolean onBroadcastChanges(AbstractContainerMenu menu) {
        if (!this.ensureItemStillInSlot()) {
            return false;
        }
        this.rangeCheck();
        this.consumeIdlePower(Actionable.MODULATE);
        this.updateLinkStatus();
        return true;
    }

    private void updateLinkStatus() {
        Component error = null;
        if (!this.consumeIdlePower(Actionable.SIMULATE)) {
            error = PlayerMessages.DeviceNotPowered.text();
        } else if (this.accessPoint == null) {
            if (this.getItem().getLinkedPosition(this.getItemStack()) == null) {
                error = PlayerMessages.DeviceNotLinked.text();
            } else if (this.linkedGrid() == null) {
                error = PlayerMessages.LinkedNetworkNotFound.text();
            } else {
                error = PlayerMessages.OutOfRange.text();
            }
        }
        this.linkStatus = new LinkStatus(error == null, error);
    }

    private @Nullable IGrid linkedGrid() {
        return this.getItem().getLinkedGrid(this.getItemStack(), this.getPlayer().level(), null);
    }

    @Override
    public boolean rangeCheck() {
        this.accessPoint = null;
        double closest = Double.MAX_VALUE;
        IGrid grid = this.linkedGrid();
        if (grid != null) {
            for (WirelessAccessPointBlockEntity candidate : grid.getMachines(WirelessAccessPointBlockEntity.class)) {
                double candidateDistance = this.getWapSqDistance(candidate);
                if (candidateDistance < closest) {
                    closest = candidateDistance;
                    this.accessPoint = candidate;
                }
            }
        }
        this.distance = Math.sqrt(closest);
        return this.accessPoint != null;
    }

    /* 与新版无线终端一致，累计闲置耗电后批量扣除，不因断网关闭菜单。 */
    public boolean consumeIdlePower(Actionable mode) {
        if (this.getPlayer().isCreative()) {
            return true;
        }
        if (this.remainingEnergyTicks > 0) {
            if (mode == Actionable.MODULATE) {
                this.remainingEnergyTicks--;
            }
            return true;
        }
        double drain = this.accessPoint == null ? 0 : AEConfig.instance().wireless_getDrainRate(this.distance);
        if (drain > 0) {
            double supplied = this.extractAEPower(10 * drain, mode, PowerMultiplier.CONFIG);
            int suppliedTicks = (int) Math.ceil(supplied / drain);
            if (mode == Actionable.MODULATE) {
                this.remainingEnergyTicks = suppliedTicks;
            }
            return suppliedTicks > 0;
        }
        return true;
    }

    @Override
    public @Nullable IGridNode getActionableNode() {
        return this.accessPoint == null ? null : this.accessPoint.getActionableNode();
    }

    @Override
    public MEStorage getInventory() {
        IGrid grid = this.linkedGrid();
        return grid == null ? NullInventory.of() : grid.getStorageService().getInventory();
    }

    public long insert(Player player, AEKey key, long amount, Actionable mode) {
        if (this.isClientSide()) {
            return 0;
        }
        if (this.getLinkStatus().connected()) {
            return StorageHelper.poweredInsert(this, this.getInventory(), key, amount, new PlayerSource(player), mode);
        }
        Component status = this.getLinkStatus().statusDescription();
        if (mode == Actionable.MODULATE && status != null) {
            player.displayClientMessage(status, false);
        }
        return 0;
    }

    @Override
    public double extractAEPower(double amount, Actionable mode, PowerMultiplier multiplier) {
        if (this.getPlayer().isCreative()) {
            return amount;
        }
        return super.extractAEPower(amount, mode, multiplier);
    }

    public record LinkStatus(boolean connected, @Nullable Component statusDescription) {
    }

    private static final class MaterialsBinding implements InternalInventoryHost {
        private final ItemStack stack;
        private final AppEngInternalInventory inventory;

        private MaterialsBinding(ItemStack stack) {
            this.stack = stack;
            this.inventory = new AppEngInternalInventory(this, ComponentPlacerData.MATERIAL_SLOT_COUNT);
            this.inventory.setEnableClientEvents(true);
            this.inventory.setFilter(new IAEItemFilter() {
                @Override
                public boolean allowInsert(InternalInventory target, int slot, ItemStack material) {
                    return ComponentPlacerItem.isAllowedMaterial(material);
                }
            });
            CompoundTag data = ItemStackData.getModData(stack);
            if (data != null) {
                this.inventory.readFromNBT(data, ComponentPlacerRegistry.MATERIALS);
            }
        }

        private AppEngInternalInventory inventory() {
            return this.inventory;
        }

        @Override
        public void saveChanges() {
            this.inventory.writeToNBT(ItemStackData.getOrCreateModData(this.stack), ComponentPlacerRegistry.MATERIALS);
        }

        @Override
        public void onChangeInventory(InternalInventory inventory, int slot) {
        }

        @Override
        public boolean isClientSide() {
            return false;
        }
    }
}
