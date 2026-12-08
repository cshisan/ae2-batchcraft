package org.ae2bc.mixin;

import appeng.client.Point;
import appeng.client.gui.WidgetContainer;
import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.client.gui.me.items.ProcessingEncodingPanel;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.ActionButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ProcessingEncodingPanel.class, remap = false)
public abstract class GuiProcessingPanelMixin {
    @Shadow @Final private ActionButton clearBtn;
    @Shadow @Final private ActionButton cycleOutputBtn;
    @Unique private boolean ae2bc$modern;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2bc$configurePanel(PatternEncodingTermScreen<?> screen, WidgetContainer widgets, CallbackInfo callback) {
        this.ae2bc$modern = ModernGui.owns(screen);
        if (this.ae2bc$modern) {
            this.clearBtn.setDisableBackground(true);
            this.cycleOutputBtn.setDisableBackground(true);
        }
    }

    /* 新版处理面板缩小两像素并左移、上移一像素，与新版插槽坐标一致。 */
    @Inject(method = "drawBackgroundLayer", at = @At("HEAD"), cancellable = true)
    private void ae2bc$modernBackground(GuiGraphics graphics, Rect2i bounds, Point mouse, CallbackInfo callback) {
        if (this.ae2bc$modern) {
            callback.cancel();
            Blitter.texture(ModernGui.texture("pattern_modes"), 256, 256).src(0, 70, 124, 66)
                    .dest(bounds.getX() + 8, bounds.getY() + bounds.getHeight() - 165).blit(graphics);
        }
    }
}
