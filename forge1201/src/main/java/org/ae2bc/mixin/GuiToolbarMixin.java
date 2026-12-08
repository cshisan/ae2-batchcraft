package org.ae2bc.mixin;

import appeng.client.Point;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.ICompositeWidget;
import appeng.client.gui.widgets.VerticalButtonBar;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

@Mixin(value = VerticalButtonBar.class, remap = false)
public abstract class GuiToolbarMixin implements ICompositeWidget {
    @Shadow private Rect2i bounds;
    @Unique private boolean ae2bc$modern;

    @Inject(method = "populateScreen", at = @At("HEAD"))
    private void ae2bc$rememberScreen(Consumer<AbstractWidget> widgets, Rect2i bounds, AEBaseScreen<?> screen, CallbackInfo callback) {
        this.ae2bc$modern = ModernGui.owns(screen);
    }

    @ModifyConstant(method = "updateBeforeRender", constant = @Constant(intValue = 4, ordinal = 0))
    private int ae2bc$modernSpacing(int spacing) {
        return this.ae2bc$modern ? 6 : spacing;
    }

    @Override
    public void drawBackgroundLayer(GuiGraphics graphics, Rect2i screenBounds, Point mouse) {
        if (this.ae2bc$modern && this.bounds.getWidth() > 0) {
            ModernGui.toolbar(graphics, screenBounds.getX() + this.bounds.getX() - 2,
                    screenBounds.getY() + this.bounds.getY() - 1,
                    this.bounds.getWidth() + 1, this.bounds.getHeight() + 4, false);
        }
    }
}
