package org.ae2bc.mixin;

import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = StyleManager.class, remap = false)
public abstract class GuiStyleMixin {
    @Inject(method = "loadStyleDoc", at = @At("RETURN"))
    private static void ae2bc$rememberStylePath(String path, CallbackInfoReturnable<ScreenStyle> callback) {
        ModernGui.registerStyle(path, callback.getReturnValue());
    }
}
