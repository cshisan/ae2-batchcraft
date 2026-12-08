package org.ae2bc.pattern;

import appeng.menu.locator.MenuLocator;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/* AE2 15 的物品定位器不保留点击面，样板子菜单需保留原始网络连接面。 */
public record Pp2mpPatternMenuLocator(int slot, @Nullable BlockHitResult hit) implements MenuLocator {
    public static Pp2mpPatternMenuLocator read(FriendlyByteBuf buffer) {
        int slot = buffer.readVarInt();
        BlockHitResult hit = buffer.readBoolean() ? buffer.readBlockHitResult() : null;
        return new Pp2mpPatternMenuLocator(slot, hit);
    }

    @Override
    public <T> @Nullable T locate(Player player, Class<T> hostType) {
        if (this.slot < 0 || this.slot >= player.getInventory().getContainerSize()) {
            return null;
        }
        ItemStack stack = player.getInventory().getItem(this.slot);
        if (stack.getItem() instanceof Pp2mpPatternItem item) {
            Pp2mpPatternMenuHost host = item.createMenuHost(player, this.slot, stack, this.hit);
            return hostType.isInstance(host) ? hostType.cast(host) : null;
        }
        return null;
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.slot);
        buffer.writeBoolean(this.hit != null);
        if (this.hit != null) {
            buffer.writeBlockHitResult(this.hit);
        }
    }
}
