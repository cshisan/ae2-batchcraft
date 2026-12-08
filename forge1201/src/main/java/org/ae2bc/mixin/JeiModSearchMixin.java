package org.ae2bc.mixin;

import net.minecraft.resources.ResourceLocation;
import org.ae2bc.Ae2bcMod;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.ListElementInfo", remap = false)
public abstract class JeiModSearchMixin {
    @Shadow
    @Final
    private ResourceLocation resourceLocation;

    /* JEI 15 没有模组别名注册 API，将别名补入原生 @ 搜索索引。 */
    @Inject(method = "getModNames", at = @At("RETURN"), cancellable = true)
    private void ae2bc$addAliases(CallbackInfoReturnable<List<String>> callback) {
        if (Ae2bcMod.MOD_ID.equals(this.resourceLocation.getNamespace())) {
            List<String> names = new ArrayList<>(callback.getReturnValue());
            names.addAll(List.of("ae2bc", "aebc", "batchcraft", "aebatchcraft"));
            callback.setReturnValue(names);
        }
    }
}
