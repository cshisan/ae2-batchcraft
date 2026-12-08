package org.ae2bc.placer;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.core.placer.DataModel;
import org.ae2bc.core.placer.Pos;
import org.ae2bc.core.placer.SelectionStatus;
import org.ae2bc.registry.component.ComponentPlacerRegistry;
import org.ae2bc.registry.component.Pp2mpUnitManagerRegistry;

public final class ComponentPlacerData {
    public static final int MATERIAL_SLOT_COUNT = 9;
    private static final String FREQUENCY = "p2pFreq";
    private static final String UNIT_ID = Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID;

    private ComponentPlacerData() {
    }

    public static ComponentPlacerSelection selection(ItemStack stack) {
        return ItemStackData.get(stack, ComponentPlacerRegistry.SELECTION, ComponentPlacerSelection.CODEC);
    }

    public static void selection(ItemStack stack, ComponentPlacerSelection selection) {
        ItemStackData.set(stack, ComponentPlacerRegistry.SELECTION, ComponentPlacerSelection.CODEC, selection);
    }

    public static ComponentPlacerPose pose(ItemStack stack) {
        return ItemStackData.getOrDefault(stack, ComponentPlacerRegistry.POSE,
                ComponentPlacerPose.CODEC, ComponentPlacerPose.DEFAULT);
    }

    public static void pose(ItemStack stack, ComponentPlacerPose settings) {
        ItemStackData.set(stack, ComponentPlacerRegistry.POSE, ComponentPlacerPose.CODEC,
                settings == null ? ComponentPlacerPose.DEFAULT : settings);
    }

    public static short frequency(ItemStack stack) {
        CompoundTag data = stack.getTagElement("Data");
        return data == null ? 0 : data.getShort(ComponentPlacerData.FREQUENCY);
    }

    public static void clearFrequency(ItemStack stack) {
        CompoundTag data = stack.getTagElement("Data");
        if (data != null) {
            data.remove(ComponentPlacerData.FREQUENCY);
            data.remove(IMemoryCard.NBT_COLOR_CODE);
        }
    }

    public static short unitId(ItemStack stack) {
        CompoundTag data = stack.getTagElement("Data");
        return data == null ? 0 : data.getShort(ComponentPlacerData.UNIT_ID);
    }

    public static void clearUnitId(ItemStack stack) {
        CompoundTag data = stack.getTagElement("Data");
        if (data != null) {
            data.remove(ComponentPlacerData.UNIT_ID);
        }
    }

    public static boolean frequencyMode(ItemStack stack) {
        return ItemStackData.getOrDefault(stack, ComponentPlacerRegistry.FREQUENCY_MODE, Codec.BOOL, false);
    }

    public static void frequencyMode(ItemStack stack, boolean frequencyMode) {
        ItemStackData.set(stack, ComponentPlacerRegistry.FREQUENCY_MODE, Codec.BOOL, frequencyMode);
    }

    public static void frequency(ItemStack stack, short frequency) {
        ComponentPlacerData.cardData(stack).putShort(ComponentPlacerData.FREQUENCY, frequency);
    }

    public static void unitId(ItemStack stack, short unitId) {
        ComponentPlacerData.cardData(stack).putShort(ComponentPlacerData.UNIT_ID, unitId);
    }

    private static CompoundTag cardData(ItemStack stack) {
        return stack.getOrCreateTagElement("Data");
    }

    public static DataModel createDataModel(ItemStack stack, boolean aeConnected) {
        ComponentPlacerPose settings = ComponentPlacerData.pose(stack);
        ComponentPlacerSelection selection = ComponentPlacerData.selection(stack);
        DataModel.Builder builder = DataModel.builder();
        builder.frequencyMode(ComponentPlacerData.frequencyMode(stack));
        builder.frequency(ComponentPlacerData.frequency(stack));
        builder.unitId(ComponentPlacerData.unitId(stack));
        builder.pos1(settings.pos());
        builder.hasCable(ComponentPlacerItem.isUsableCable(ComponentPlacerData.markedCable(stack)));
        builder.hasPart(ComponentPlacerItem.isUsablePart(ComponentPlacerData.markedPart(stack)));
        builder.aeConnected(aeConnected);
        if (selection == null) {
            builder.pos2(new Pos(0, 0, 0));
            builder.selection(SelectionStatus.INCOMPLETE);
            builder.hasSelection(false);
        } else {
            builder.pos2(new Pos(selection.sizeX(), selection.sizeY(), selection.sizeZ()));
            builder.selection(selection.validate());
            builder.hasSelection(true);
        }
        return builder.build();
    }

    public static ItemStack markedCable(ItemStack stack) {
        return ComponentPlacerData.markedItem(stack, ComponentPlacerRegistry.CABLE);
    }

    public static ItemStack markedPart(ItemStack stack) {
        return ComponentPlacerData.markedItem(stack, ComponentPlacerRegistry.PART);
    }

    private static ItemStack markedItem(ItemStack stack, String key) {
        GenericStack marker = ItemStackData.getGenericStack(stack, key);
        if (marker != null && marker.what() instanceof AEItemKey itemKey) {
            return itemKey.toStack().copyWithCount(1);
        }
        return ItemStack.EMPTY;
    }
}
