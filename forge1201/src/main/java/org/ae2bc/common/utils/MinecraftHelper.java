package org.ae2bc.common.utils;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.util.ConfigInventory;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.ae2bc.common.Utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class MinecraftHelper {
    public static List<GenericStack> inventoryStacks(ConfigInventory inventory) {
        List<GenericStack> stacks = new ArrayList<>(inventory.size());
        for (int slot = 0; slot < inventory.size(); slot++) {
            stacks.add(inventory.getStack(slot));
        }
        return stacks;
    }

    public static void restoreInventory(ConfigInventory inventory, List<GenericStack> stacks) {
        for (int slot = 0; slot < inventory.size(); slot++) {
            inventory.setStack(slot, slot < stacks.size() ? stacks.get(slot) : null);
        }
    }

    public static ListTag keyCountMap2listTag(Map<AEKey, Long> map) {
        ListTag listtag = new ListTag();
        for (Map.Entry<AEKey, Long> entry : map.entrySet()) {
            GenericStack stack = new GenericStack(entry.getKey(), entry.getValue());
            listtag.add(GenericStack.writeTag(stack));
        }
        return listtag;
    }

    public static void listTag2keyCountMap(CompoundTag data, String datName, Map<AEKey, Long> map) {
        map.clear();
        ListTag listTag = data.getList(datName, Tag.TAG_COMPOUND);
        for (int index = 0; index < listTag.size(); index++) {
            CompoundTag tag = listTag.getCompound(index);
            GenericStack stack = GenericStack.readTag(tag);
            if (stack != null && stack.amount() > 0) {
                map.merge(stack.what(), stack.amount(), Utils::saturatingAdd);
            }
        }
    }

    public static Supplier<Level> level(Player player) {
        return player::level;
    }
}
