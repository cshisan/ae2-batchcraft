package org.ae2bc.pattern;

import appeng.api.config.*;
import appeng.api.implementations.menuobjects.IPortableTerminal;
import appeng.api.implementations.menuobjects.ItemMenuHost;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.storage.MEStorage;
import appeng.api.storage.SupplierStorage;
import appeng.api.util.IConfigManager;
import appeng.helpers.IPatternTerminalLogicHost;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.menu.ISubMenu;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocator;
import appeng.parts.encoding.EncodingMode;
import appeng.parts.encoding.PatternEncodingLogic;
import appeng.util.ConfigInventory;
import appeng.util.ConfigManager;
import com.mojang.serialization.Codec;
import lombok.Getter;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.common.utils.MinecraftHelper;
import org.ae2bc.core.pattern.PatternBatchCount;
import org.ae2bc.registry.component.ComponentRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public final class Pp2mpPatternMenuHost extends ItemMenuHost
        implements IPatternTerminalMenuHost, IPatternTerminalLogicHost, IPortableTerminal, IActionHost {
    private final PatternEncodingLogic logic;
    // AE2 15 按库存对象身份校验菜单，包装器必须稳定，底层网络仍实时解析。
    private final MEStorage inventory = new SupplierStorage(() -> {
        IGrid grid = this.getGrid();
        return grid == null ? null : grid.getStorageService().getInventory();
    });
    private final ItemStack boundStack;
    @Getter
    private final ConfigInventory realOutputMarker = ConfigInventory.configStacks(null, 1, this::markForSave, true);
    private final IConfigManager configManager;
    private final MenuLocator locator;
    private final @Nullable BlockHitResult hitResult;
    private final Level boundLevel;
    private final @Nullable MinecraftServer server;
    @Getter
    private MaterialOutputAttr outputAttr = MaterialOutputAttr.EMPTY;
    @Getter
    private long batchCount = PatternBatchCount.DEFAULT;
    private boolean loading = true;
    private boolean draftDirty;
    private volatile @Nullable IGridNode actionableNode;

    public Pp2mpPatternMenuHost(
            Pp2mpPatternItem item,
            Player player,
            int slot,
            ItemStack stack,
            @Nullable BlockHitResult hit
    ) {
        super(player, slot, stack);
        this.locator = new Pp2mpPatternMenuLocator(slot, hit);
        this.hitResult = hit;
        this.boundLevel = player.level();
        this.server = this.boundLevel.getServer();
        this.boundStack = this.getItemStack();
        this.logic = new PatternEncodingLogic(this);
        this.logic.setMode(EncodingMode.PROCESSING);
        this.loadDraft();
        this.loading = false;
        this.configManager = new ConfigManager(() -> {
        });
        this.configManager.registerSetting(Settings.SORT_BY, SortOrder.NAME);
        this.configManager.registerSetting(Settings.VIEW_MODE, ViewItems.ALL);
        this.configManager.registerSetting(Settings.SORT_DIRECTION, SortDir.ASCENDING);
        this.getActionableNode();
    }

    @Override
    public PatternEncodingLogic getLogic() {
        return this.logic;
    }

    @Override
    public Level getLevel() {
        return this.getPlayer().level();
    }

    @Override
    public void markForSave() {
        if (!this.loading && !this.boundLevel.isClientSide()) {
            this.draftDirty = true;
        }
    }

    /* 优先恢复草稿；旧样板缺少组件时直接沿用正式配方。 */
    private void loadDraft() {
        Pp2mpPatternDraft draft = ItemStackData.get(this.boundStack, ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC);
        if (draft != null) {
            MinecraftHelper.restoreInventory(this.logic.getEncodedInputInv(), draft.inputs());
            MinecraftHelper.restoreInventory(this.logic.getEncodedOutputInv(), draft.outputs());
            this.outputAttr = draft.outputAttr();
            this.batchCount = draft.batchCount();
            this.realOutputMarker.setStack(0, draft.realOutputMarker().orElse(null));
            return;
        }
        this.outputAttr = ItemStackData.getOrDefault(this.boundStack, ComponentRegistry.MATERIAL_OUTPUT_CONFIG,
                MaterialOutputAttr.CODEC, MaterialOutputAttr.EMPTY);
        this.batchCount = ItemStackData.getOrDefault(this.boundStack, ComponentRegistry.PATTERN_BATCH_COUNT,
                Codec.LONG, PatternBatchCount.DEFAULT);
        this.realOutputMarker.setStack(0, ItemStackData.getGenericStack(this.boundStack,
                ComponentRegistry.REAL_OUTPUT_MARKER));
        ItemStack pattern = Pp2mpPatternItem.toVanillaPattern(this.boundStack);
        if (!pattern.isEmpty()) {
            this.logic.getEncodedPatternInv().setItemDirect(0, pattern);
        }
    }

    public void setOutputAttr(MaterialOutputAttr outputAttr) {
        if (!this.outputAttr.equals(outputAttr)) {
            this.outputAttr = outputAttr;
            this.markForSave();
        }
    }

    public void setBatchCount(long batchCount) {
        if (this.batchCount != batchCount) {
            this.batchCount = batchCount;
            this.markForSave();
        }
    }

    @Override
    public boolean onBroadcastChanges(AbstractContainerMenu menu) {
        if (this.getItemStack().isEmpty() || this.getItemStack().getItem() != this.boundStack.getItem()) {
            return false;
        }
        this.saveDraft();
        return super.onBroadcastChanges(menu);
    }

    /* 读取当前槽位，旧菜单不得覆盖换入或拆分后的样板。 */
    @Override
    public ItemStack getItemStack() {
        Integer slot = this.getSlot();
        return slot == null ? super.getItemStack() : this.getPlayer().getInventory().getItem(slot);
    }

    /* 旧版菜单会缓存节点与能源，使用宿主实时解析的网络能源保持断连语义。 */
    @Override
    public double extractAEPower(double amount, Actionable mode, PowerMultiplier multiplier) {
        IGrid grid = this.getGrid();
        return grid == null ? 0 : grid.getEnergyService().extractAEPower(amount, mode, multiplier);
    }

    /* 合并本轮编辑后保存；空白样板清空可合并，已编码样板保留显式空草稿。 */
    public void saveDraft() {
        if (!this.draftDirty || this.boundLevel.isClientSide()
                || this.boundStack.isEmpty() || this.getItemStack() != this.boundStack) {
            return;
        }
        Pp2mpPatternDraft draft = new Pp2mpPatternDraft(
                MinecraftHelper.inventoryStacks(this.logic.getEncodedInputInv()),
                MinecraftHelper.inventoryStacks(this.logic.getEncodedOutputInv()),
                this.outputAttr, this.batchCount, Optional.ofNullable(this.realOutputMarker.getStack(0)));
        if (draft.isEmpty() && !Pp2mpPatternItem.hasPatternData(this.boundStack)) {
            ItemStackData.remove(this.boundStack, ComponentRegistry.PATTERN_DRAFT);
        } else if (!draft.equals(ItemStackData.get(this.boundStack, ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC))) {
            ItemStackData.set(this.boundStack, ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC, draft);
        }
        this.draftDirty = false;
    }

    /* 正式编写成功后移除已提交草稿，不清空仍在显示的编辑内容。 */
    public void discardDraft() {
        ItemStackData.remove(this.boundStack, ComponentRegistry.PATTERN_DRAFT);
        this.draftDirty = false;
    }

    @Override
    public MEStorage getInventory() {
        return this.inventory;
    }

    @Override
    public IConfigManager getConfigManager() {
        return this.configManager;
    }

    @Override
    public void returnToMainMenu(Player player, ISubMenu subMenu) {
        MenuOpener.open(Pp2mpEncodingTermMenu.TYPE, player, this.locator, true);
    }

    @Override
    public ItemStack getMainMenuIcon() {
        return this.getItemStack().copyWithCount(1);
    }

    public boolean wasOpenedOnBlock() {
        return this.hitResult != null;
    }

    /* 库存和能源共用同一个有效节点，避免仅能读取库存却无法执行存取。 */
    @Nullable
    public IGrid getGrid() {
        IGridNode node = this.getActionableNode();
        return node == null ? null : node.getGrid();
    }

    /* 只在服务端主线程刷新节点，避免合成计算线程查询区块时与主线程互等。 */
    @Override
    @Nullable
    public IGridNode getActionableNode() {
        if (this.server != null && this.server.isSameThread()) {
            this.actionableNode = this.resolveActionableNode();
        }
        return this.actionableNode;
    }

    /* 校验原绑定世界、距离和节点状态，不为菜单加载区块。 */
    @Nullable
    private IGridNode resolveActionableNode() {
        if (this.hitResult == null || MinecraftHelper.level(this.getPlayer()).get() != this.boundLevel
                || !this.boundLevel.isLoaded(this.hitResult.getBlockPos())) {
            return null;
        }

        double sqr = this.getPlayer().distanceToSqr(
                this.hitResult.getBlockPos().getX() + 0.5,
                this.hitResult.getBlockPos().getY() + 0.5,
                this.hitResult.getBlockPos().getZ() + 0.5
        );
        if (sqr > 64.0) {
            return null;
        }

        IGridNode node = GridHelper.getExposedNode(this.boundLevel, this.hitResult.getBlockPos(),
                this.hitResult.getDirection());
        if (node == null || !node.isActive()) {
            return null;
        }
        return node;
    }
}
