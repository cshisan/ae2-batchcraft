package org.ae2bc.mixin;

import appeng.client.gui.Icon;
import appeng.client.gui.style.Blitter;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Icon.class, remap = false)
public abstract class GuiIconMixin {
    /* 新旧图集中部分按钮坐标与尺寸不同，不能只替换 states.png。 */
    @Inject(method = "getBlitter", at = @At("HEAD"), cancellable = true)
    private void ae2bc$modernIcon(CallbackInfoReturnable<Blitter> callback) {
        if (!ModernGui.active()) {
            return;
        }
        Icon icon = (Icon) (Object) this;
        callback.setReturnValue(switch (icon) {
            case TOOLBAR_BUTTON_BACKGROUND -> ModernGui.toolbarBackground(false, false);
            case HORIZONTAL_TAB -> ModernGui.icon(128, 128, 22, 22);
            case HORIZONTAL_TAB_SELECTED -> ModernGui.icon(128, 150, 22, 22);
            case HORIZONTAL_TAB_FOCUS -> ModernGui.icon(150, 128, 22, 22);
            case TAB_BUTTON_BACKGROUND -> ModernGui.icon(160, 192, 20, 20);
            default -> ModernGui.icon(icon.x, icon.y, icon.width, icon.height);
        });
    }
}
