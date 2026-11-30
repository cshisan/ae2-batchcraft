package org.ae2bc.pattern;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.helpers.InventoryAction;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.GuiSync;
import appeng.menu.guisync.PacketWritable;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.menu.slot.FakeSlot;
import appeng.menu.slot.RestrictedInputSlot;
import appeng.parts.encoding.EncodingMode;
import appeng.util.ConfigInventory;
import lombok.Getter;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.core.Direction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.Ae2bcMod;
import org.ae2bc.core.constant.Pp2mpEncodingTermKeys;
import org.ae2bc.core.pattern.DirectionHelper;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.core.pattern.PatternBatchCount;
import org.ae2bc.registry.component.ComponentRegistry;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public final class Pp2mpEncodingTermMenu extends PatternEncodingTermMenu {
    public static final MenuType<Pp2mpEncodingTermMenu> TYPE = MenuTypeBuilder
            .create(Pp2mpEncodingTermMenu::new, Pp2mpPatternMenuHost.class)
            .buildUnregistered(ResourceLocation.fromNamespaceAndPath(Ae2bcMod.MOD_ID, "pp2mp_encoding_term"));
    public static final SlotSemantic REAL_OUTPUT_MARKER = SlotSemantics.register("AE2BC_REAL_OUTPUT_MARKER", false);
    private final Pp2mpPatternMenuHost patternHost;
    private final ConfigInventory realOutputMarker;
    private final @Getter FakeSlot realOutputMarkerSlot;
    @GuiSync(30012)
    private OutputAttrSync syncedOutputAttr;

    @Getter
    @GuiSync(30010)
    private long batchCount;
    @GuiSync(30011)
    private long maximumBatchCount = PatternBatchCount.DEFAULT;

    public Pp2mpEncodingTermMenu(int id, Inventory inventory, Pp2mpPatternMenuHost host) {
        super(TYPE, id, inventory, host, true);
        this.patternHost = host;
        this.realOutputMarker = host.getRealOutputMarker();
        this.mode = EncodingMode.PROCESSING;
        this.registerClientAction(Pp2mpEncodingTermKeys.PATTERN_OUTPUT_ATTR, int[].class, this::setOutputConfigFromClient);
        this.registerClientAction(Pp2mpEncodingTermKeys.BATCH_COUNT, Long.class, this::setBatchCountFromClient);
        this.registerClientAction(Pp2mpEncodingTermKeys.RESET_RECIPE_CONFIG, this::resetRecipeConfiguration);
        ((RestrictedInputSlot) this.getSlots(SlotSemantics.BLANK_PATTERN).getFirst()).setAllowEdit(false);
        ((RestrictedInputSlot) this.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst()).setAllowEdit(false);
        this.realOutputMarkerSlot = new FakeSlot(this.realOutputMarker.createMenuWrapper(), 0);
        this.addSlot(this.realOutputMarkerSlot, Pp2mpEncodingTermMenu.REAL_OUTPUT_MARKER);
        this.realOutputMarkerSlot.setEmptyTooltip(() -> List.of(
                Component.translatable("gui.ae2_batchcraft.pattern.real_output_marker"),
                Component.translatable("gui.ae2_batchcraft.pattern.real_output_marker.hint")));

        this.batchCount = host.getBatchCount();
        this.syncedOutputAttr = new OutputAttrSync(host.getOutputAttr());
    }

    @Override
    public void broadcastChanges() {
        if (this.isServerSide() && this.patternHost != null) {
            this.normalizeOutputModes();
            this.syncedOutputAttr = new OutputAttrSync(this.patternHost.getOutputAttr());
            this.maximumBatchCount = this.calcMaxBatchCount();
            this.batchCount = PatternBatchCount.validate(this.batchCount, this.maximumBatchCount).value();
            this.patternHost.setBatchCount(this.batchCount);
        }
        super.broadcastChanges();
    }

    /* 关闭菜单时提交本轮未同步的草稿，不触发正式编写。 */
    @Override
    public void removed(@NonNull Player player) {
        this.patternHost.saveDraft();
        super.removed(player);
    }

    @Override
    public void onServerDataSync(@NonNull ShortSet updatedFields) {
        super.onServerDataSync(updatedFields);
        if (updatedFields.contains((short) 30012)) {
            this.patternHost.setOutputAttr(this.syncedOutputAttr.value());
        }
        if (updatedFields.contains((short) 30010)) {
            this.patternHost.setBatchCount(this.batchCount);
        }
    }

    /* 槽位材料变化后立即清除不兼容方式，空槽仅保留普通、掉落和放置。 */
    @Override
    public void onSlotChange(@NonNull Slot slot) {
        super.onSlotChange(slot);
        if (this.isServerSide() && this.patternHost != null) {
            int index = this.getSlots(SlotSemantics.PROCESSING_INPUTS).indexOf(slot);
            if (index >= 0 && !this.supportsOutputMode(index, this.mode(index))) {
                this.patternHost.setOutputAttr(this.patternHost.getOutputAttr().withMode(index, MaterialOutputMode.NORMAL));
            }
        }
    }

    /* 编码和同步均校验完整槽位，兼容直接更新库存及旧样板遗留的非法配置。 */
    private void normalizeOutputModes() {
        if (this.patternHost == null) {
            return;
        }
        List<Slot> inputs = this.getSlots(SlotSemantics.PROCESSING_INPUTS);
        for (int slot = 0; slot < inputs.size(); slot++) {
            if (!this.supportsOutputMode(slot, this.mode(slot))) {
                this.patternHost.setOutputAttr(this.patternHost.getOutputAttr().withMode(slot, MaterialOutputMode.NORMAL));
            }
        }
    }

    @Override
    public void setMode(EncodingMode mode) {
        if (mode != EncodingMode.PROCESSING) {
            return;
        }
        super.setMode(EncodingMode.PROCESSING);
    }

    /* 快捷加载新配方前清除旧材料配置与批次数量，并通过菜单动作同步服务端。 */
    public void resetRecipeConfiguration() {
        this.patternHost.setOutputAttr(MaterialOutputAttr.EMPTY);
        this.batchCount = PatternBatchCount.DEFAULT;
        this.patternHost.setBatchCount(this.batchCount);
        this.realOutputMarker.clear();
        if (this.isClientSide()) {
            this.sendClientAction(Pp2mpEncodingTermKeys.RESET_RECIPE_CONFIG);
        }
    }

    @Override
    public void clear() {
        this.resetRecipeConfiguration();
        super.clear();
    }

    /* 独立虚拟槽复用 AE2 的数量编辑与流体标记，不参与普通产物轮换。 */
    @Override
    public boolean isProcessingPatternSlot(@Nullable Slot slot) {
        return slot != null && (slot == this.realOutputMarkerSlot
                ? this.hasFakeInputs() : super.isProcessingPatternSlot(slot));
    }

    public boolean hasFakeInputs() {
        if (this.patternHost == null || this.mode != EncodingMode.PROCESSING) {
            return false;
        }
        ConfigInventory inputs = this.patternHost.getLogic().getEncodedInputInv();
        for (int index = 0; index < inputs.size(); index++) {
            if (this.mode(index) == MaterialOutputMode.FAKE_CRAFTING_CONVERTER
                    && inputs.getStack(index) != null) {
                return true;
            }
        }
        return false;
    }

    public @Nullable GenericStack getRealOutputMarker() {
        return this.realOutputMarker.getStack(0);
    }

    @Override
    public void setFilter(int slotIndex, @NonNull ItemStack item) {
        if (slotIndex == this.realOutputMarkerSlot.index && !this.hasFakeInputs()) {
            return;
        }
        super.setFilter(slotIndex, item);
    }

    @Override
    public void doAction(@NonNull ServerPlayer player, @NonNull InventoryAction action, int slot, long id) {
        if (slot == this.realOutputMarkerSlot.index && !this.hasFakeInputs()) {
            return;
        }
        super.doAction(player, action, slot, id);
    }

    /* 先构建并校验候选样板，全部通过后才扣减空白样板或覆盖原样板。 */
    @Override
    public void encode() {
        if (this.isClientSide()) {
            super.encode();
            return;
        }

        Pp2mpPatternMenuHost host = this.patternHost;
        this.normalizeOutputModes();
        List<GenericStack> inputs = host.getLogic().getEncodedInputInv().toList();
        List<GenericStack> outputs = host.getLogic().getEncodedOutputInv().toList();
        String error = this.validateEncoding(inputs, outputs);
        if (error != null) {
            this.showEncodingError(error);
            return;
        }
        ItemStack hostedBeforeEncode = host.getItemStack();
        if (hostedBeforeEncode.isEmpty()) {
            return;
        }
        boolean wasBlank = !Pp2mpPatternItem.hasPatternData(hostedBeforeEncode);
        int originalCount = hostedBeforeEncode.getCount();
        ItemStack result;
        try {
            ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern(inputs, outputs);
            result = Pp2mpPatternItem.encodePattern(encoded, this.patternHost.getOutputAttr());
            GenericStack marker = this.hasFakeInputs() ? this.getRealOutputMarker() : null;
            if (marker != null) {
                result.set(ComponentRegistry.REAL_OUTPUT_MARKER, marker);
            }
            if (this.batchCount != PatternBatchCount.DEFAULT) {
                result.set(ComponentRegistry.PATTERN_BATCH_COUNT, this.batchCount);
            }
            AEItemKey definition = AEItemKey.of(result);
            if (definition == null) {
                this.showEncodingError("invalid");
                return;
            }
            Pp2mpTaskPlan.singleDefinition(new Pp2mpPatternDetails(definition, this.getPlayer().level()));
        } catch (IllegalArgumentException | ArithmeticException exception) {
            this.showEncodingError("invalid");
            return;
        }

        Slot outputSlot = this.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst();
        if (!wasBlank || originalCount == 1) {
            ItemStack hosted = host.getItemStack();
            hosted.setCount(1);
            hosted.applyComponents(result.getComponentsPatch());
            MaterialOutputAttr encodedConfig = result.get(ComponentRegistry.MATERIAL_OUTPUT_CONFIG);
            if (encodedConfig == null) {
                hosted.remove(ComponentRegistry.MATERIAL_OUTPUT_CONFIG);
            } else {
                hosted.set(ComponentRegistry.MATERIAL_OUTPUT_CONFIG, encodedConfig);
            }
            if (this.batchCount == PatternBatchCount.DEFAULT) {
                hosted.remove(ComponentRegistry.PATTERN_BATCH_COUNT);
            } else {
                hosted.set(ComponentRegistry.PATTERN_BATCH_COUNT, this.batchCount);
            }
            if (!result.has(ComponentRegistry.REAL_OUTPUT_MARKER)) {
                hosted.remove(ComponentRegistry.REAL_OUTPUT_MARKER);
            }
            outputSlot.set(ItemStack.EMPTY);
            host.discardDraft();
            return;
        }

        host.getItemStack().shrink(1);
        outputSlot.set(ItemStack.EMPTY);
        host.saveDraft();

        ItemStack remainder = result.copy();
        this.getPlayer().getInventory().add(remainder);
        if (!remainder.isEmpty()) {
            this.getPlayer().drop(remainder, false);
        }
    }

    /* 不查询离线编码时不可用的转换器、机器或网络，仅校验样板本身。 */
    private @Nullable String validateEncoding(List<GenericStack> inputs, List<GenericStack> outputs) {
        if (inputs.stream().allMatch(Objects::isNull)) {
            return "missing_input";
        }
        GenericStack firstOutput = outputs.getFirst();
        if (firstOutput == null) {
            return this.hasFakeInputs() ? "missing_fake_output" : "missing_output";
        }
        if (inputs.stream().anyMatch(stack -> stack != null && stack.amount() <= 0)
                || outputs.stream().anyMatch(stack -> stack != null && stack.amount() <= 0)) {
            return "invalid";
        }
        if (this.hasFakeInputs()) {
            GenericStack marker = this.getRealOutputMarker();
            if (marker == null) {
                return "missing_marker";
            }
            if (marker.amount() <= 0) {
                return "invalid_marker";
            }
            if (marker.what().equals(firstOutput.what())) {
                return "marker_is_fake_output";
            }
        }
        return this.validateBatchCount(this.batchCount).result() == PatternBatchCount.Result.VALID
                ? null : "invalid_batch";
    }

    private void showEncodingError(String error) {
        this.getPlayer().displayClientMessage(
                Component.translatable("message.ae2_batchcraft.pattern.encode." + error)
                        .withStyle(ChatFormatting.RED), false);
    }

    public MaterialOutputMode mode(int slot) {
        return this.patternHost.getOutputAttr().mode(slot);
    }

    public long getMaximumBatchCount() {
        return Math.max(PatternBatchCount.DEFAULT, this.maximumBatchCount);
    }

    public void setBatchCount(long requested) {
        this.maximumBatchCount = this.calcMaxBatchCount();
        this.batchCount = PatternBatchCount.validate(requested, this.maximumBatchCount).value();
        this.patternHost.setBatchCount(this.batchCount);
        if (this.isClientSide()) {
            this.sendClientAction(Pp2mpEncodingTermKeys.BATCH_COUNT, this.batchCount);
        }
    }

    private void setBatchCountFromClient(Long requested) {
        if (this.isClientSide() || requested == null || this.mode != EncodingMode.PROCESSING) {
            return;
        }
        this.setBatchCount(requested);
    }

    private PatternBatchCount.Validation validateBatchCount(long requested) {
        return PatternBatchCount.validate(requested, this.calcMaxBatchCount());
    }

    /* 直接读取编码库存数量，避免槽位显示栈转换和临时数组复制。 */
    private long calcMaxBatchCount() {
        if (this.mode != EncodingMode.PROCESSING || this.patternHost == null) {
            return PatternBatchCount.DEFAULT;
        }
        ConfigInventory inputs = this.patternHost.getLogic().getEncodedInputInv();
        ConfigInventory outputs = this.patternHost.getLogic().getEncodedOutputInv();
        long[] amounts = new long[inputs.size() + outputs.size() + 1];
        for (int slot = 0; slot < inputs.size(); slot++) {
            amounts[slot] = inputs.getAmount(slot);
        }
        for (int slot = 0; slot < outputs.size(); slot++) {
            amounts[inputs.size() + slot] = outputs.getAmount(slot);
        }
        GenericStack marker = this.hasFakeInputs() ? this.getRealOutputMarker() : null;
        if (marker != null && marker.amount() > 0) {
            amounts[amounts.length - 1] = marker.amount();
        }
        return PatternBatchCount.maximum(amounts);
    }

    public void setOutputMode(int slot, MaterialOutputMode mode) {
        Direction direction = mode == MaterialOutputMode.FAKE_CRAFTING_CONVERTER
                ? null
                : this.outputDirection(slot);
        this.setOutputAttr(slot, direction, mode);
    }

    public void outputDirection(int slot, @Nullable Direction direction) {
        if (this.mode(slot) == MaterialOutputMode.FAKE_CRAFTING_CONVERTER) {
            return;
        }
        this.setOutputAttr(slot, direction, this.mode(slot));
    }

    public @Nullable Direction outputDirection(int slot) {
        return this.patternHost.getOutputAttr().direction(slot);
    }

    /* 直接校验编码资源，避免从显示物品栈往返转换。 */
    public boolean supportsOutputMode(int slot, MaterialOutputMode mode) {
        if (mode == null || DirectionHelper.invalidSlot(slot)
                || slot >= this.getSlots(SlotSemantics.PROCESSING_INPUTS).size()) {
            return false;
        }
        if (mode == MaterialOutputMode.NORMAL) {
            return true;
        }
        GenericStack input = this.patternHost.getLogic().getEncodedInputInv().getStack(slot);
        return input == null ? mode != MaterialOutputMode.FAKE_CRAFTING_CONVERTER
                : this.modeSupports(mode, input);
    }

    public void setOutputAttr(int slot, @Nullable Direction direction, MaterialOutputMode mode) {
        if (!this.supportsOutputMode(slot, mode)) {
            return;
        }
        Direction safeDirection = mode == MaterialOutputMode.FAKE_CRAFTING_CONVERTER ? null : direction;
        this.patternHost.setOutputAttr(this.patternHost.getOutputAttr().withDirection(slot, safeDirection).withMode(slot, mode));
        if (this.isClientSide()) {
            this.sendClientAction(Pp2mpEncodingTermKeys.PATTERN_OUTPUT_ATTR, new int[]{
                    slot,
                    safeDirection == null ? 0 : safeDirection.ordinal() + 1,
                    mode.id()
            });
        }
    }

    private void setOutputConfigFromClient(int[] action) {
        if (this.isClientSide() || action == null || action.length != 3 || this.mode != EncodingMode.PROCESSING
                || DirectionHelper.invalidSlot(action[0])
                || action[0] >= this.getSlots(SlotSemantics.PROCESSING_INPUTS).size()) {
            return;
        }
        MaterialOutputMode mode = MaterialOutputMode.fromId(action[2]);
        if (mode.id() != action[2] || action[1] < 0 || action[1] > Direction.values().length) {
            return;
        }
        Direction direction = action[1] == 0 ? null : Direction.values()[action[1] - 1];
        this.setOutputAttr(action[0], direction, mode);
    }

    private boolean modeSupports(MaterialOutputMode mode, GenericStack input) {
        return switch (mode) {
            case NORMAL -> true;
            case DROP, FAKE_CRAFTING_CONVERTER -> input.what() instanceof AEItemKey;
            case PLACE ->
                    input.what() instanceof AEFluidKey || (input.what() instanceof AEItemKey itemKey && itemKey.getItem() instanceof BlockItem);
        };
    }

    /* AE2 的自定义同步字段要求使用 record，直接复用现有配置编解码器。 */
    public record OutputAttrSync(MaterialOutputAttr value) implements PacketWritable {
        public OutputAttrSync(RegistryFriendlyByteBuf data) {
            this(MaterialOutputAttr.STREAM_CODEC.decode(data));
        }

        @Override
        public void writeToPacket(@NonNull RegistryFriendlyByteBuf data) {
            MaterialOutputAttr.STREAM_CODEC.encode(data, this.value);
        }
    }
}
