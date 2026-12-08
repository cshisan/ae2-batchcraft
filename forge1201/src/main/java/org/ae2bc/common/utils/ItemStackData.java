package org.ae2bc.common.utils;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.Ae2bcMod;

/**
 * Stores mod-owned item state in the 1.20.1 ItemStack tag.
 */
public final class ItemStackData {
    public static final Codec<AEKey> KEY_CODEC = CompoundTag.CODEC.comapFlatMap(tag -> {
        AEKey key = AEKey.fromTagGeneric(tag);
        return key == null ? DataResult.error(() -> "Invalid AE key") : DataResult.success(key);
    }, AEKey::toTagGeneric);
    public static final Codec<GenericStack> STACK_CODEC = CompoundTag.CODEC.comapFlatMap(tag -> {
        GenericStack stack = GenericStack.readTag(tag);
        return stack == null || stack.amount() <= 0
                ? DataResult.error(() -> "Invalid resource stack") : DataResult.success(stack);
    }, GenericStack::writeTag);
    private static final String ROOT = "ae2_batchcraft";

    private ItemStackData() {
    }

    public static CompoundTag getModData(ItemStack stack) {
        return stack.getTagElement(ItemStackData.ROOT);
    }

    public static CompoundTag getOrCreateModData(ItemStack stack) {
        return stack.getOrCreateTagElement(ItemStackData.ROOT);
    }

    public static <T> T get(ItemStack stack, String key, Codec<T> codec) {
        return ItemStackData.get(stack.getTag(), key, codec);
    }

    public static <T> T get(CompoundTag itemTag, String key, Codec<T> codec) {
        CompoundTag root = itemTag == null ? null : itemTag.getCompound(ItemStackData.ROOT);
        if (root == null || !root.contains(key)) {
            return null;
        }
        return codec.parse(NbtOps.INSTANCE, root.get(key)).result().orElse(null);
    }

    public static <T> T getOrDefault(ItemStack stack, String key, Codec<T> codec, T fallback) {
        T value = ItemStackData.get(stack, key, codec);
        return value == null ? fallback : value;
    }

    public static GenericStack getGenericStack(ItemStack stack, String key) {
        return ItemStackData.getGenericStack(stack.getTag(), key);
    }

    public static GenericStack getGenericStack(CompoundTag itemTag, String key) {
        CompoundTag root = itemTag == null ? null : itemTag.getCompound(ItemStackData.ROOT);
        if (root == null || !root.contains(key, Tag.TAG_COMPOUND)) {
            return null;
        }
        return GenericStack.readTag(root.getCompound(key));
    }

    public static void setGenericStack(ItemStack stack, String key, GenericStack value) {
        if (value == null) {
            ItemStackData.remove(stack, key);
        } else {
            stack.getOrCreateTagElement(ItemStackData.ROOT).put(key, GenericStack.writeTag(value));
        }
    }

    public static void setGenericStack(CompoundTag itemTag, String key, GenericStack value) {
        if (value == null) {
            ItemStackData.remove(itemTag, key);
            return;
        }
        CompoundTag root = itemTag.getCompound(ItemStackData.ROOT);
        itemTag.put(ItemStackData.ROOT, root);
        root.put(key, GenericStack.writeTag(value));
    }

    public static <T> void set(ItemStack stack, String key, Codec<T> codec, T value) {
        if (value == null) {
            ItemStackData.remove(stack, key);
            return;
        }
        CompoundTag itemTag = stack.getOrCreateTag();
        ItemStackData.set(itemTag, key, codec, value);
    }

    public static <T> void set(CompoundTag itemTag, String key, Codec<T> codec, T value) {
        if (value == null) {
            CompoundTag root = itemTag.getCompound(ItemStackData.ROOT);
            root.remove(key);
            if (root.isEmpty()) {
                itemTag.remove(ItemStackData.ROOT);
            }
            return;
        }
        Tag encoded = codec.encodeStart(NbtOps.INSTANCE, value).result().orElse(null);
        if (encoded == null) {
            Ae2bcMod.LOGGER.error("Could not encode item data '{}'.", key);
            return;
        }
        CompoundTag root = itemTag.getCompound(ItemStackData.ROOT);
        itemTag.put(ItemStackData.ROOT, root);
        root.put(key, encoded);
    }

    public static void remove(ItemStack stack, String key) {
        CompoundTag root = stack.getTagElement(ItemStackData.ROOT);
        if (root == null) {
            return;
        }
        root.remove(key);
        if (root.isEmpty()) {
            CompoundTag itemTag = stack.getTag();
            if (itemTag != null) {
                itemTag.remove(ItemStackData.ROOT);
                if (itemTag.isEmpty()) {
                    stack.setTag(null);
                }
            }
        }
    }

    public static void remove(CompoundTag itemTag, String key) {
        CompoundTag root = itemTag.getCompound(ItemStackData.ROOT);
        root.remove(key);
        if (root.isEmpty()) {
            itemTag.remove(ItemStackData.ROOT);
        }
    }
}
