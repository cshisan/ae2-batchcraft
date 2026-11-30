package org.ae2bc.pattern;

import appeng.api.config.Settings;
import appeng.api.config.SortDir;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.implementations.menuobjects.ItemMenuHost;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.storage.ILinkStatus;
import appeng.api.storage.MEStorage;
import appeng.api.storage.SupplierStorage;
import appeng.api.util.IConfigManager;
import appeng.api.util.KeyTypeSelection;
import appeng.api.util.KeyTypeSelectionHost;
import appeng.helpers.IPatternTerminalLogicHost;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.menu.ISubMenu;
import appeng.menu.MenuOpener;
import appeng.menu.locator.ItemMenuHostLocator;
import appeng.parts.encoding.EncodingMode;
import appeng.parts.encoding.PatternEncodingLogic;
import appeng.util.ConfigInventory;
import lombok.Getter;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.ae2bc.common.utils.MinecraftHelper;
import org.ae2bc.core.pattern.PatternBatchCount;
import org.ae2bc.registry.component.ComponentRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public final class Pp2mpPatternMenuHost extends ItemMenuHost<Pp2mpPatternItem>
        implements IPatternTerminalMenuHost, IPatternTerminalLogicHost, KeyTypeSelectionHost, IActionHost {
    private final PatternEncodingLogic logic;
    private final ItemStack boundStack;
    @Getter
    private final ConfigInventory realOutputMarker = ConfigInventory.configStacks(1)
            .allowOverstacking(true).changeListener(this::markForSave).build();
    @Getter
    private MaterialOutputAttr outputAttr = MaterialOutputAttr.EMPTY;
    @Getter
    private long batchCount = PatternBatchCount.DEFAULT;
    private boolean loading = true;
    private boolean draftDirty;
    private final IConfigManager configManager;
    private final KeyTypeSelection keyTypeSelection;
    private final @Nullable BlockHitResult hitResult;
    private final Level boundLevel;
    private final @Nullable MinecraftServer server;
    private volatile @Nullable IGridNode actionableNode;

    public Pp2mpPatternMenuHost(
            Pp2mpPatternItem item,
            Player player,
            ItemMenuHostLocator locator,
            @Nullable BlockHitResult hitResult
    ) {
        super(item, player, locator);
        this.hitResult = hitResult;
        this.boundLevel = player.level();
        this.server = this.boundLevel.getServer();
        this.boundStack = this.getItemStack();
        this.logic = new PatternEncodingLogic(this);
        this.logic.setMode(EncodingMode.PROCESSING);
        this.loadDraft();
        this.loading = false;
        this.keyTypeSelection = new KeyTypeSelection(() -> {
        }, keyType -> true);
        this.configManager = IConfigManager.builder(() -> {
                })
                .registerSetting(Settings.SORT_BY, SortOrder.NAME)
                .registerSetting(Settings.VIEW_MODE, ViewItems.ALL)
                .registerSetting(Settings.SORT_DIRECTION, SortDir.ASCENDING)
                .build();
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
        Pp2mpPatternDraft draft = this.boundStack.get(ComponentRegistry.PATTERN_DRAFT);
        if (draft != null) {
            this.logic.getEncodedInputInv().readFromList(draft.inputs());
            this.logic.getEncodedOutputInv().readFromList(draft.outputs());
            this.outputAttr = draft.outputAttr();
            this.batchCount = draft.batchCount();
            this.realOutputMarker.setStack(0, draft.realOutputMarker().orElse(null));
            return;
        }
        this.outputAttr = this.boundStack.getOrDefault(ComponentRegistry.MATERIAL_OUTPUT_CONFIG, MaterialOutputAttr.EMPTY);
        this.batchCount = this.boundStack.getOrDefault(ComponentRegistry.PATTERN_BATCH_COUNT, PatternBatchCount.DEFAULT);
        this.realOutputMarker.setStack(0, this.boundStack.get(ComponentRegistry.REAL_OUTPUT_MARKER));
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
    public void tick() {
        this.saveDraft();
    }

    /* 合并本轮编辑后保存；空白样板清空可合并，已编码样板保留显式空草稿。 */
    public void saveDraft() {
        if (!this.draftDirty || this.boundLevel.isClientSide()
                || this.boundStack.isEmpty() || this.getItemStack() != this.boundStack) {
            return;
        }
        Pp2mpPatternDraft draft = new Pp2mpPatternDraft(
                this.logic.getEncodedInputInv().toList(), this.logic.getEncodedOutputInv().toList(),
                this.outputAttr, this.batchCount, Optional.ofNullable(this.realOutputMarker.getStack(0)));
        if (draft.isEmpty() && !Pp2mpPatternItem.hasPatternData(this.boundStack)) {
            this.boundStack.remove(ComponentRegistry.PATTERN_DRAFT);
        } else if (!draft.equals(this.boundStack.get(ComponentRegistry.PATTERN_DRAFT))) {
            this.boundStack.set(ComponentRegistry.PATTERN_DRAFT, draft);
        }
        this.draftDirty = false;
    }

    /* 正式编写成功后移除已提交草稿，不清空仍在显示的编辑内容。 */
    public void discardDraft() {
        this.boundStack.remove(ComponentRegistry.PATTERN_DRAFT);
        this.draftDirty = false;
    }

    @Override
    public MEStorage getInventory() {
        return new SupplierStorage(() -> {
            IGrid grid = this.getGrid();
            return grid == null ? null : grid.getStorageService().getInventory();
        });
    }

    @Override
    public ILinkStatus getLinkStatus() {
        return this.getActionableNode() == null ? ILinkStatus.ofDisconnected() : ILinkStatus.ofConnected();
    }

    @Override
    public IConfigManager getConfigManager() {
        return this.configManager;
    }

    @Override
    public KeyTypeSelection getKeyTypeSelection() {
        return this.keyTypeSelection;
    }

    @Override
    public void returnToMainMenu(Player player, ISubMenu subMenu) {
        if (this.getLocator() != null) {
            MenuOpener.open(Pp2mpEncodingTermMenu.TYPE, player, this.getLocator(), true);
        }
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

        IGridNode node = GridHelper.getExposedNode(
                this.boundLevel, this.hitResult.getBlockPos(),
                this.hitResult.getDirection()
        );
        if (node == null || !node.isActive()) {
            return null;
        }
        return node;
    }
}
