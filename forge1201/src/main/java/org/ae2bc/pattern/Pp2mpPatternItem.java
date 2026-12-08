package org.ae2bc.pattern;

import appeng.api.implementations.menuobjects.IMenuItem;
import appeng.api.implementations.menuobjects.ItemMenuHost;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.core.definitions.AEItems;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.crafting.pattern.EncodedPatternItem;
import appeng.menu.AEBaseMenu;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.util.InteractionUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.ae2bc.Ae2bcMod;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.common.utils.MinecraftHelper;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.core.pattern.PatternBatchCount;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.component.ComponentRegistry;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Pp2mpPatternItem extends EncodedPatternItem implements IMenuItem {
    public Pp2mpPatternItem() {
        super(new Item.Properties().stacksTo(64));
    }

    public static ItemStack encodePattern(ItemStack vanillaPattern, MaterialOutputAttr config) {
        if (vanillaPattern.isEmpty() || !Pp2mpPatternItem.hasPatternData(vanillaPattern)) {
            throw new IllegalArgumentException("Expected an encoded AE2 pattern");
        }

        ItemStack pp2mpPattern = new ItemStack(ItemRegistry.PP2MP_PATTERN.get());
        Pp2mpPatternItem.copyAePatternData(vanillaPattern, pp2mpPattern);
        boolean hasData = Pp2mpPatternItem.hasPatternData(vanillaPattern);
        if (hasData && config != null && !config.isEmpty()) {
            ItemStackData.set(pp2mpPattern, ComponentRegistry.MATERIAL_OUTPUT_CONFIG, MaterialOutputAttr.CODEC, config);
        }
        return pp2mpPattern;
    }

    public static ItemStack toVanillaPattern(ItemStack pp2mpPattern) {
        if (pp2mpPattern.getItem() != ItemRegistry.PP2MP_PATTERN.get() || !Pp2mpPatternItem.hasPatternData(pp2mpPattern)) {
            return ItemStack.EMPTY;
        }

        ItemStack vanillaPattern = Pp2mpPatternItem.createVanillaPattern();
        Pp2mpPatternItem.copyAePatternData(pp2mpPattern, vanillaPattern);
        return vanillaPattern;
    }

    private static boolean hasAePatternData(@Nullable CompoundTag tag) {
        return tag != null && tag.contains("in", Tag.TAG_LIST) && tag.contains("out", Tag.TAG_LIST);
    }

    public static boolean hasPatternData(ItemStack stack) {
        return Pp2mpPatternItem.hasAePatternData(stack.getTag());
    }

    private static ItemStack createVanillaPattern() {
        return AEItems.PROCESSING_PATTERN.stack();
    }

    private static void copyAePatternData(ItemStack source, ItemStack target) {
        CompoundTag tag = source.getTag();
        if (tag != null && Pp2mpPatternItem.hasAePatternData(tag)) {
            CompoundTag recipe = target.getOrCreateTag();
            recipe.put("in", tag.getList("in", Tag.TAG_COMPOUND).copy());
            recipe.put("out", tag.getList("out", Tag.TAG_COMPOUND).copy());
        }
    }

    public static void registerProperties(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(
                ItemRegistry.PP2MP_PATTERN.get(),
                new ResourceLocation(Ae2bcMod.MOD_ID, "encoded"),
                (stack, level, entity, seed) -> Pp2mpPatternItem.hasPatternData(stack) ? 1.0F : 0.0F
        ));
    }

    /* 空白样板含草稿时仍可堆叠，正式编码后独占一个槽位。 */
    @Override
    public int getMaxStackSize(ItemStack stack) {
        return Pp2mpPatternItem.hasPatternData(stack) ? 1 : 64;
    }

    @Override
    public @Nullable Pp2mpPatternDetails decode(ItemStack stack, @Nullable Level level, boolean tryRecovery) {
        return this.decode(AEItemKey.of(stack), level);
    }

    /* 仅解析正式配方，草稿和无法解码的样板按 AE2 约定返回空。 */
    @Override
    public @Nullable Pp2mpPatternDetails decode(@Nullable AEItemKey definition, @Nullable Level level) {
        if (definition == null || !Pp2mpPatternItem.hasAePatternData(definition.getTag())) {
            return null;
        }
        try {
            return new Pp2mpPatternDetails(definition, level);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    /* 添加悬浮提示 */
    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flags) {
        if (Pp2mpPatternItem.hasPatternData(stack)) {
            super.appendHoverText(stack, level, lines, flags);
        }
        List<Component> pp2mpLines = new ArrayList<>();
        // 添加输出配置
        this.appendMaterialOutputAttr(stack, level, pp2mpLines);
        // 添加批次数量
        this.appendBatchCount(stack, pp2mpLines);
        GenericStack marker = ItemStackData.getGenericStack(stack, ComponentRegistry.REAL_OUTPUT_MARKER);
        if (marker != null) {
            pp2mpLines.add(Component.translatable("tooltip.ae2_batchcraft.real_output_marker",
                            marker.what().getDisplayName())
                    .withStyle(ChatFormatting.GRAY));
        }
        if (!pp2mpLines.isEmpty()) {
            if (!lines.isEmpty()) {
                lines.add(Component.empty());
            }
            lines.add(Component.translatable("tooltip.ae2_batchcraft.pp2mp_config")
                    .withStyle(ChatFormatting.AQUA));
            lines.addAll(pp2mpLines);
        }
    }

    /* 添加批次数量提示 */
    private void appendBatchCount(ItemStack stack, List<Component> lines) {
        Long batchCount = ItemStackData.get(stack, ComponentRegistry.PATTERN_BATCH_COUNT, com.mojang.serialization.Codec.LONG);
        if (batchCount != null && batchCount > PatternBatchCount.DEFAULT) {
            lines.add(Component.translatable("tooltip.ae2_batchcraft.pattern_batch_count", batchCount)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    /* 复用安全解码入口读取原始槽位，草稿和无效配方不生成输出配置提示。 */
    private void appendMaterialOutputAttr(ItemStack stack, @Nullable Level level, List<Component> lines) {
        MaterialOutputAttr config = ItemStackData.get(stack, ComponentRegistry.MATERIAL_OUTPUT_CONFIG, MaterialOutputAttr.CODEC);
        if (stack.isEmpty() || config == null || config.isEmpty()) {
            return;
        }
        Pp2mpPatternDetails details = this.decode(stack, level, false);
        if (details == null || !(details.getDelegate() instanceof AEProcessingPattern encodedPattern)) {
            return;
        }
        List<GenericStack> inputs = Arrays.asList(encodedPattern.getSparseInputs());
        int lastSlot = inputs.size() - 1;
        while (lastSlot >= 0 && inputs.get(lastSlot) == null) {
            lastSlot--;
        }
        for (int slot = 0; slot <= lastSlot; slot++) {
            GenericStack input = inputs.get(slot);
            MaterialOutputMode mode = config.mode(slot);
            if (input == null && mode == MaterialOutputMode.FAKE_CRAFTING_CONVERTER) {
                mode = MaterialOutputMode.NORMAL;
            }
            Direction direction = config.direction(slot);
            if (mode == MaterialOutputMode.NORMAL && direction == null) {
                continue;
            }
            Component directionName = Component.translatable(
                    direction == null
                            ? "gui.ae2_batchcraft.direction.auto"
                            : "gui.ae2_batchcraft.direction." + direction.getName()
            );
            Component modeName = Component.translatable(
                    "gui.ae2_batchcraft.pattern.output_mode." + mode.name());
            if (input != null && mode == MaterialOutputMode.FAKE_CRAFTING_CONVERTER) {
                lines.add(Component.translatable("tooltip.ae2_batchcraft.fake_crafting_converter_input.entry",
                        input.what().getDisplayName()).withStyle(ChatFormatting.GRAY));
            } else {
                Component inputName = input == null
                        ? Component.translatable("gui.ae2_batchcraft.pattern.empty_input_slot", slot + 1)
                        : input.what().getDisplayName();
                lines.add(Component.translatable("tooltip.ae2_batchcraft.material_output_config.entry",
                                inputName, directionName, modeName)
                        .withStyle(ChatFormatting.GRAY));
            }
        }
    }

    @Override
    public @NonNull InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        this.clearAttr(stack, player, hand);
        if (!level.isClientSide()) {
            MenuOpener.open(Pp2mpEncodingTermMenu.TYPE, player, MenuLocators.forHand(player, hand));
        }
        InteractionResult result = InteractionResult.sidedSuccess(level.isClientSide());
        return new InteractionResultHolder<>(result, stack);
    }

    @Override
    public @NonNull InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (this.clearAttr(stack, player, context.getHand())) {
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
        }
        IGridNode node = GridHelper.getExposedNode(
                context.getLevel(),
                context.getClickedPos(),
                context.getClickedFace()
        );
        if (node == null || !node.isActive()) {
            return InteractionResult.PASS;
        }
        if (context.getLevel().isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        int slot = -1;
        for (int index = 0; index < player.getInventory().getContainerSize(); index++) {
            if (player.getInventory().getItem(index) == context.getItemInHand()) {
                slot = index;
                break;
            }
        }
        if (slot < 0) {
            return InteractionResult.PASS;
        }
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(),
                context.getClickedPos(), context.isInside());
        MenuOpener.open(Pp2mpEncodingTermMenu.TYPE, player, new Pp2mpPatternMenuLocator(slot, hit));
        return InteractionResult.SUCCESS;
    }

    /* 新子菜单会先于旧菜单关闭而创建，必须提前提交草稿。 */
    @Override
    public @Nullable ItemMenuHost getMenuHost(Player player, int slot, ItemStack stack, @Nullable BlockPos pos) {
        BlockHitResult hit = pos == null ? null : new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        return this.createMenuHost(player, slot, stack, hit);
    }

    public Pp2mpPatternMenuHost createMenuHost(Player player, int slot, ItemStack stack, @Nullable BlockHitResult hit) {
        if (player.containerMenu instanceof AEBaseMenu menu
                && menu.getTarget() instanceof Pp2mpPatternMenuHost host) {
            host.saveDraft();
        }
        return new Pp2mpPatternMenuHost(this, player, slot, stack, hit);
    }

    private boolean clearAttr(ItemStack stack, Player player, InteractionHand hand) {
        if (!InteractionUtil.isInAlternateUseMode(player) || !Pp2mpPatternItem.hasPatternData(stack)) {
            return false;
        }
        if (MinecraftHelper.level(player).get().isClientSide()) {
            return true;
        }

        player.setItemInHand(hand, new ItemStack(ItemRegistry.PP2MP_PATTERN.get()));
        return true;
    }
}
