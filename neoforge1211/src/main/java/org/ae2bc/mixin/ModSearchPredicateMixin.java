package org.ae2bc.mixin;

import appeng.api.stacks.AEKey;
import appeng.menu.me.common.GridInventoryEntry;
import org.ae2bc.Ae2bcMod;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "appeng.client.gui.me.search.ModSearchPredicate", remap = false)
public abstract class ModSearchPredicateMixin {
    @Shadow
    @Final
    private String term;

    /* 仅补充本模组的简称匹配，其余资源和搜索词保留 AE2 原生规则。 */
    @Inject(method = "test(Lappeng/menu/me/common/GridInventoryEntry;)Z", at = @At("HEAD"), cancellable = true)
    private void ae2bc$matchModAlias(GridInventoryEntry gridInventoryEntry, CallbackInfoReturnable<Boolean> cir) {
        if ("ae2bc".contains(this.term) || "aebc".contains(this.term) || "aebatchcraft".contains(this.term) || "batchcraft".contains(this.term)) {
            AEKey key = gridInventoryEntry.getWhat();
            if (key != null && Ae2bcMod.MOD_ID.equals(key.getModId())) {
                cir.setReturnValue(true);
            }
        }
    }
}
