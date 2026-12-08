package org.ae2bc.fake_crafting_converter;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import appeng.block.AEBaseEntityBlock;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.util.InteractionUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.ae2bc.registry.BlockRegistry;
import org.ae2bc.registry.ItemRegistry;
import org.jspecify.annotations.NonNull;

public final class FakeCraftingConverterBlock extends AEBaseEntityBlock<FakeCraftingConverterBlockEntity> {
    public FakeCraftingConverterBlock() {
        super(Properties.of().strength(3.5f).requiresCorrectToolForDrops().noOcclusion());
    }

    @Override
    public FakeCraftingConverterBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return BlockRegistry.FAKE_CRAFTING_CONVERTER_ENTITY.get().create(pos, state);
    }

    @Override
    public FakeCraftingConverterBlockEntity getBlockEntity(net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FakeCraftingConverterBlockEntity converter ? converter : null;
    }

    private InteractionResult openMenu(Level level, BlockPos pos, Player player) {
        FakeCraftingConverterBlockEntity converter = this.getBlockEntity(level, pos);
        if (converter == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            if (converter.hasFrequencyConflict()) {
                player.displayClientMessage(Component.translatable(
                        "message.ae2_batchcraft.fake_crafting_converter.frequency_conflict",
                        Short.toUnsignedInt(converter.getFrequency())), false);
            }
            MenuOpener.open(FakeCraftingConverterMenu.TYPE, player, MenuLocators.forBlockEntity(converter));
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public @NonNull InteractionResult use(
            BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit
    ) {
        ItemStack heldItem = player.getItemInHand(hand);
        if (!(heldItem.getItem() instanceof IMemoryCard memoryCard) || hand == InteractionHand.OFF_HAND) {
            return this.openMenu(level, pos, player);
        }
        FakeCraftingConverterBlockEntity converter = this.getBlockEntity(level, pos);
        if (converter == null) {
            return InteractionResult.FAIL;
        }
        if (level.isClientSide()) {
            return InteractionResult.sidedSuccess(true);
        }
        if (InteractionUtil.isInAlternateUseMode(player)) {
            if (converter.getFrequency() == 0) {
                memoryCard.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
                return InteractionResult.SUCCESS;
            }
            CompoundTag settings = new CompoundTag();
            settings.putString("p2pType", BuiltInRegistries.ITEM.getKey(ItemRegistry.PP2MP_INPUT.get()).toString());
            settings.putShort("p2pFreq", converter.getFrequency());
            memoryCard.setMemoryCardContents(heldItem, this.getDescriptionId(), settings);
            memoryCard.notifyUser(player, MemoryCardMessages.SETTINGS_SAVED);
            return InteractionResult.SUCCESS;
        }
        ResourceLocation storedId = ResourceLocation.tryParse(memoryCard.getData(heldItem).getString("p2pType"));
        Item storedType = storedId == null ? null : BuiltInRegistries.ITEM.get(storedId);
        short storedFrequency = memoryCard.getData(heldItem).getShort("p2pFreq");
        if (storedType != ItemRegistry.PP2MP_INPUT.get() || storedFrequency == 0) {
            memoryCard.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
            return InteractionResult.SUCCESS;
        }
        if (!converter.setFrequency(storedFrequency)) {
            player.displayClientMessage(Component.translatable(
                    "message.ae2_batchcraft.fake_crafting_converter.frequency_used",
                    Short.toUnsignedInt(storedFrequency)), false);
            return InteractionResult.SUCCESS;
        }
        memoryCard.notifyUser(player, MemoryCardMessages.SETTINGS_LOADED);
        return InteractionResult.SUCCESS;
    }
}
