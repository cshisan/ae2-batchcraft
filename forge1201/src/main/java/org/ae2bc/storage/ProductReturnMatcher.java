package org.ae2bc.storage;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.core.unit.ReturnMode;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;

public class ProductReturnMatcher {
    // 这些原版字段在新版分别迁移为独立组件，其余根标签对应 CUSTOM_DATA。
    private static final Set<String> COMPONENT_TAGS = Set.of(
            "Damage", "RepairCost", "Unbreakable", "Enchantments", "StoredEnchantments", "HideFlags",
            "CanDestroy", "CanPlaceOn", "AttributeModifiers", "CustomModelData", "Trim",
            "BlockEntityTag", "BlockStateTag", "EntityTag", "Potion", "CustomPotionEffects", "CustomPotionColor",
            "SkullOwner", "ChargedProjectiles", "Charged", "map", "Decorations", "MapColor",
            "LodestonePos", "LodestoneDimension", "LodestoneTracked", "Fireworks", "Explosion",
            "generation", "author", "title", "resolved", "pages", "filtered_pages", "filtered_title",
            "Items", "BucketVariantTag", "Age", "Health", "HuntingCooldown", "BucketVariantTagVariant",
            "NoAI", "Silent", "NoGravity", "Glowing", "Invulnerable", "Variant", "instrument",
            "Recipes", "Effects", "effects", "debug_stick_state");
    private static final Set<String> DISPLAY_COMPONENT_TAGS = Set.of("Name", "Lore", "color", "MapColor");

    @Nullable
    public static AEKey find(AEKey returned, Iterable<AEKey> declared, ReturnMode mode) {
        if (returned == null || declared == null || mode == null) {
            return null;
        }

        for (AEKey declaredKey : declared) {
            if (ProductReturnMatcher.matches(returned, declaredKey, mode)) {
                return declaredKey;
            }
        }
        return null;
    }

    @Nullable
    public static AEKey find(AEKey returned, Map<AEKey, ?> declared, ReturnMode mode) {
        if (returned == null || declared == null || mode == null) {
            return null;
        }
        // 内置键的 equals 已保证同类；扩展键仍保留 matches 的显式类型边界。
        if (mode == ReturnMode.STRICT_FULL && (returned instanceof AEItemKey || returned instanceof AEFluidKey)) {
            return declared.containsKey(returned) ? returned : null;
        }
        return ProductReturnMatcher.find(returned, declared.keySet(), mode);
    }

    /* 模糊匹配优先结算真正主产物，避免同注册 ID 的副产物抢占完成计数。 */
    @Nullable
    public static AEKey find(
            AEKey returned, Map<AEKey, ?> declared, ReturnMode mode, @Nullable AEKey primary
    ) {
        if (primary != null && declared.containsKey(primary) && ProductReturnMatcher.matches(returned, primary, mode)) {
            return primary;
        }
        return ProductReturnMatcher.find(returned, declared, mode);
    }

    public static boolean matches(AEKey returned, AEKey declared, ReturnMode mode) {
        if (returned == null || declared == null || mode == null || returned.getClass() != declared.getClass()) {
            return false;
        }

        return switch (mode) {
            case STRICT_FULL -> returned.equals(declared);
            case STRICT_IGNORE_NBT -> ProductReturnMatcher.ignoringNbt(returned, declared);
            case STRICT_CHECK_RID -> ProductReturnMatcher.matchesRegistryId(returned, declared);
            default -> true;
        };
    }

    private static boolean ignoringNbt(AEKey returned, AEKey declared) {
        if (returned instanceof AEItemKey returnedItem && declared instanceof AEItemKey declaredItem) {
            if (returnedItem.getItem() != declaredItem.getItem()) {
                return false;
            }
            return ProductReturnMatcher.componentTags(returnedItem.toStack())
                    .equals(ProductReturnMatcher.componentTags(declaredItem.toStack()));
        }
        return returned.fuzzyEquals(declared, FuzzyMode.IGNORE_ALL);
    }

    /* 仅投影旧版 NBT 中的原版组件字段，不修改样板和产物的原始标签。 */
    private static CompoundTag componentTags(ItemStack stack) {
        CompoundTag source = stack.getTag();
        CompoundTag result = new CompoundTag();
        if (source == null) {
            return result;
        }
        for (String key : ProductReturnMatcher.COMPONENT_TAGS) {
            Tag value = source.get(key);
            if (value != null) {
                result.put(key, value.copy());
            }
        }
        CompoundTag display = source.getCompound("display");
        CompoundTag displayComponents = new CompoundTag();
        for (String key : ProductReturnMatcher.DISPLAY_COMPONENT_TAGS) {
            Tag value = display.get(key);
            if (value != null) {
                displayComponents.put(key, value.copy());
            }
        }
        if (!displayComponents.isEmpty()) {
            result.put("display", displayComponents);
        }
        return result;
    }

    private static boolean matchesRegistryId(AEKey returned, AEKey declared) {
        return returned.getPrimaryKey() == declared.getPrimaryKey();
    }
}
