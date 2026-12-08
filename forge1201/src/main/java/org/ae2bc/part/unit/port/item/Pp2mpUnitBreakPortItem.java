package org.ae2bc.part.unit.port.item;

import appeng.items.parts.PartItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import org.ae2bc.part.unit.port.part.Pp2mpUnitBreakPortPart;
import org.jspecify.annotations.NonNull;

public final class Pp2mpUnitBreakPortItem extends PartItem<Pp2mpUnitBreakPortPart> {
    public Pp2mpUnitBreakPortItem(Item.Properties properties) {
        super(properties, Pp2mpUnitBreakPortPart.class, Pp2mpUnitBreakPortPart::new);
    }

    @Override
    public boolean isEnchantable(@NonNull ItemStack stack) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getEnchantmentValue() {
        return 10;
    }

    /* 1.20.1 使用 Forge 附魔钩子，等价于新版采掘、掉落和耐久附魔标签。 */
    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        return enchantment.category.canEnchant(Items.DIAMOND_PICKAXE);
    }

    @Override
    public boolean isBookEnchantable(@NonNull ItemStack stack, @NonNull ItemStack book) {
        return true;
    }
}
