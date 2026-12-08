package org.ae2bc.placer;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import appeng.api.implementations.parts.ICablePart;
import appeng.api.parts.BusSupport;
import appeng.api.parts.IPartItem;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.upgrades.UpgradeInventories;
import appeng.api.upgrades.Upgrades;
import appeng.api.util.AEColor;
import appeng.core.AEConfig;
import appeng.core.definitions.AEItems;
import appeng.items.tools.powered.WirelessTerminalItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import org.ae2bc.common.network.Ae2bcNetwork;
import org.ae2bc.core.placer.SelectionStatus;
import org.ae2bc.placer.packet.ComponentPlacerServerPacket;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.List;

public final class ComponentPlacerItem extends WirelessTerminalItem implements IMemoryCard {
    private static final ResourceKey<Block> EXTENDED_CHARGER = ResourceKey.create(Registries.BLOCK,
            new ResourceLocation("extendedae", "ex_charger"));

    public ComponentPlacerItem() {
        super(AEConfig.instance().getWirelessTerminalBattery(), new Properties().stacksTo(1));
    }

    /* 放置模式拦截范围选择；频率模式交给目标自身的内存卡交互。 */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getUseBlock() == Event.Result.DENY) {
            return;
        }
        ItemStack stack = event.getEntity().getItemInHand(event.getHand());
        if (!(stack.getItem() instanceof ComponentPlacerItem)) {
            if (event.getHand() != InteractionHand.MAIN_HAND
                    || !event.getEntity().getMainHandItem().isEmpty()) {
                return;
            }
            stack = event.getEntity().getOffhandItem();
            if (!(stack.getItem() instanceof ComponentPlacerItem)) {
                return;
            }
        }
        if (ComponentPlacerItem.isFrequencyMode(stack)) {
            if (event.getHand() == InteractionHand.MAIN_HAND && !event.getEntity().isSecondaryUseActive()
                    && event.getLevel().getBlockState(event.getPos()).getBlockHolder()
                    .is(ComponentPlacerItem.EXTENDED_CHARGER)) {
                event.setUseItem(Event.Result.DENY);
                event.setUseBlock(Event.Result.ALLOW);
            }
            return;
        }
        ComponentPlacerItem.select(
                event.getEntity(), stack, event.getLevel(), event.getPos(),
                event.getEntity().isSecondaryUseActive()
        );
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        event.setCanceled(true);
    }

    /* 通过客户端按住 Shift 滚轮切换放置模式和频率模式。 */
    @OnlyIn(Dist.CLIENT)
    public static void handleScroll(InputEvent.MouseScrollingEvent event) {
        if (!Screen.hasShiftDown() || event.getScrollDelta() == 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || minecraft.player == null) {
            return;
        }
        ItemStack held = ComponentPlacerItem.getHeldPlacer(minecraft.player);
        if (held.isEmpty()) {
            return;
        }
        boolean frequencyMode = !ComponentPlacerData.frequencyMode(held);
        ComponentPlacerData.frequencyMode(held, frequencyMode);
        Ae2bcNetwork.CHANNEL.sendToServer(new ComponentPlacerServerPacket(frequencyMode));
        event.setCanceled(true);
    }

    public static ItemStack getHeldPlacer(Player player) {
        ItemStack mainHand = player.getMainHandItem();
        if (mainHand.getItem() instanceof ComponentPlacerItem) return mainHand;
        ItemStack offHand = player.getOffhandItem();
        return offHand.getItem() instanceof ComponentPlacerItem ? offHand : ItemStack.EMPTY;
    }

    public static boolean isFrequencyMode(ItemStack stack) {
        return ComponentPlacerData.frequencyMode(stack);
    }

    /* 保存放置范围，并将无效范围显式映射到对应的语言条目。 */
    private static void select(Player player, ItemStack stack, Level level, BlockPos pos, boolean secondary) {
        if (level.isClientSide()) {
            return;
        }
        if (secondary) {
            ComponentPlacerData.selection(stack, ComponentPlacerSelection.start(level.dimension().location(), pos));
            ComponentPlacerData.pose(stack, ComponentPlacerData.pose(stack).resetOffsets());
            player.displayClientMessage(Component.translatable(
                    "message.ae2_batchcraft.component_placer.first_set", pos.toShortString()), false);
            return;
        }
        ComponentPlacerSelection selection = ComponentPlacerData.selection(stack);
        if (selection == null || selection.second() != null
                || !selection.dimension().equals(level.dimension().location())) {
            return;
        }
        ComponentPlacerSelection updated = selection.complete(pos);
        SelectionStatus status = updated.validate();
        if (status == SelectionStatus.VALID) {
            ComponentPlacerData.selection(stack, updated);
            player.displayClientMessage(Component.translatable(
                    "message.ae2_batchcraft.component_placer.selection_set",
                    updated.sizeX(), updated.sizeY(), updated.sizeZ()), false);
        } else {
            String messageKey = "message.ae2_batchcraft.component_placer.selection_not_allowed";
            if (status == SelectionStatus.TOO_LARGE) {
                messageKey = "message.ae2_batchcraft.component_placer.selection_too_large";
            }
            player.displayClientMessage(Component.translatable(messageKey), false);
        }
    }

    public static boolean isUsableCable(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof IPartItem<?> item)) return false;
        return item.createPart() instanceof ICablePart cable && cable.supportsBuses() == BusSupport.CABLE;
    }

    public static boolean isUsablePart(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof IPartItem<?> item
                && !ICablePart.class.isAssignableFrom(item.getPartClass());
    }

    public static boolean isAllowedMaterial(ItemStack stack) {
        return isUsableCable(stack) || isUsablePart(stack);
    }

    public static boolean hasCraftingCard(ItemStack stack) {
        return stack.getItem() instanceof ComponentPlacerItem item
                && item.getUpgrades(stack).isInstalled(AEItems.CRAFTING_CARD);
    }

    /* 目标未处理交互时，频率模式沿用内存卡的清除行为。 */
    @Override
    public @NonNull InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();
        boolean secondary = player.isSecondaryUseActive();
        if (ComponentPlacerItem.isFrequencyMode(stack)) {
            if (secondary) {
                if (!context.getLevel().isClientSide()) {
                    stack.removeTagKey("Config");
                    stack.removeTagKey("Data");
                    this.notifyUser(player, MemoryCardMessages.SETTINGS_CLEARED);
                }
                return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
            }
            return InteractionResult.PASS;
        }
        if (!secondary) {
            ComponentPlacerSelection selection = ComponentPlacerData.selection(stack);
            if (selection == null || selection.second() != null
                    || !selection.dimension().equals(context.getLevel().dimension().location())) {
                return InteractionResult.PASS;
            }
        }
        ComponentPlacerItem.select(player, stack, context.getLevel(), context.getClickedPos(), secondary);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
    }

    /* 潜行时仍允许目标接收内存卡交互。 */
    @Override
    public boolean doesSneakBypassUse(
            @NonNull ItemStack stack, @NonNull LevelReader level,
            @NonNull BlockPos pos, @NonNull Player player
    ) {
        return ComponentPlacerItem.isFrequencyMode(stack);
    }

    @Override
    public void notifyUser(Player player, MemoryCardMessages message) {
        AEItems.MEMORY_CARD.asItem().notifyUser(player, message);
    }

    @Override
    public void setMemoryCardContents(ItemStack stack, String settingsName, CompoundTag data) {
        ((IMemoryCard) AEItems.MEMORY_CARD.asItem()).setMemoryCardContents(stack, settingsName, data);
    }

    @Override
    public String getSettingsName(ItemStack stack) {
        return ((IMemoryCard) AEItems.MEMORY_CARD.asItem()).getSettingsName(stack);
    }

    @Override
    public CompoundTag getData(ItemStack stack) {
        return ((IMemoryCard) AEItems.MEMORY_CARD.asItem()).getData(stack);
    }

    @Override
    public AEColor[] getColorCode(ItemStack stack) {
        return ((IMemoryCard) AEItems.MEMORY_CARD.asItem()).getColorCode(stack);
    }

    /* 频率模式展示 AE2 内存卡保存的来源和频率。 */
    @OnlyIn(Dist.CLIENT)
    @Override
    public void appendHoverText(
            ItemStack stack, Level level, List<Component> lines, TooltipFlag advancedTooltips
    ) {
        super.appendHoverText(stack, level, lines, advancedTooltips);
        if (ComponentPlacerItem.isFrequencyMode(stack)) {
            AEItems.MEMORY_CARD.asItem().appendHoverText(stack, level, lines, advancedTooltips);
        }
    }

    @Override
    public MenuType<?> getMenuType() {
        return ComponentPlacerMenu.TYPE;
    }

    /* 客户端只确认右键交互，由服务端打开菜单，避免旧版 AE2 在客户端触发菜单断言。 */
    @Override
    public @NonNull InteractionResultHolder<ItemStack> use(
            @NonNull Level level, @NonNull Player player, @NonNull InteractionHand hand
    ) {
        if (level.isClientSide()) {
            return InteractionResultHolder.success(player.getItemInHand(hand));
        }
        return super.use(level, player, hand);
    }

    /* 与新版无线终端一致，未连接或没电时仍允许操作本地材料。 */
    @Override
    protected boolean checkPreconditions(ItemStack stack, Player player) {
        return !stack.isEmpty() && stack.getItem() == this;
    }

    @Override
    public ComponentPlacerMenuHost getMenuHost(Player player, int slot, ItemStack stack, @Nullable BlockPos pos) {
        return new ComponentPlacerMenuHost(player, slot, stack,
                (p, subMenu) -> this.openFromInventory(p, slot, true));
    }

    @Override
    public IUpgradeInventory getUpgrades(ItemStack stack) {
        return UpgradeInventories.forItem(stack, 3, (changedStack, upgrades) ->
                this.setAEMaxPowerMultiplier(changedStack, 1 + Upgrades.getEnergyCardMultiplier(upgrades))
        );
    }
}
