package org.ae2bc.mixin;

import appeng.api.util.AEColor;
import appeng.block.networking.CableBusColor;
import appeng.blockentity.networking.CableBusBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.ae2bc.part.Pp2mpIndicatorColor;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CableBusColor.class, remap = false)
public abstract class PartModelColorMixin {
    /* 独立 tint 标识仅为本模组状态灯使用新版颜色，保留原生线缆和 P2P 的调色。 */
    @Inject(method = "getColor", at = @At("HEAD"), cancellable = true, remap = true)
    private void ae2bc$modernPartColor(BlockState state, @Nullable BlockAndTintGetter level,
                                       @Nullable BlockPos pos, int tintIndex, CallbackInfoReturnable<Integer> callback) {
        int variant = tintIndex - Pp2mpIndicatorColor.MODEL_TINT_OFFSET;
        if (variant < 1 || variant > 3) {
            return;
        }
        AEColor color = AEColor.TRANSPARENT;
        if (level != null && pos != null && level.getBlockEntity(pos) instanceof CableBusBlockEntity cableBus) {
            color = cableBus.getColor();
        }
        callback.setReturnValue(Pp2mpIndicatorColor.getVariantByTintIndex(color, variant));
    }
}
