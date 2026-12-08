package org.ae2bc.mixin;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.Scrollbar;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Scrollbar.class, remap = false)
public abstract class GuiScrollbarMixin {
    /* 新版滚动条使用独立图片，保留旧 API 的位置、尺寸和滚动范围计算。 */
    @Redirect(method = "drawForegroundLayer", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/Scrollbar$Style;enabledBlitter()Lappeng/client/gui/style/Blitter;"))
    private Blitter ae2bc$enabledImage(Scrollbar.Style style) {
        return this.ae2bc$image(style, false);
    }

    @Redirect(method = "drawForegroundLayer", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/Scrollbar$Style;disabledBlitter()Lappeng/client/gui/style/Blitter;"))
    private Blitter ae2bc$disabledImage(Scrollbar.Style style) {
        return this.ae2bc$image(style, true);
    }

    private Blitter ae2bc$image(Scrollbar.Style style, boolean disabled) {
        if (ModernGui.active() && (style == Scrollbar.DEFAULT || style == Scrollbar.SMALL)) {
            String name = (style == Scrollbar.SMALL ? "small_scroller" : "big_scroller") + (disabled ? "_disabled" : "");
            return Blitter.texture(ModernGui.texture(name), style.handleWidth(), style.handleHeight())
                    .src(0, 0, style.handleWidth(), style.handleHeight());
        }
        return disabled ? style.disabledBlitter() : style.enabledBlitter();
    }
}
