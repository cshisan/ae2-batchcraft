package org.ae2bc.mixin;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.TabButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.client.screen.component.ModernGui;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TabButton.class, remap = false)
public abstract class GuiTabButtonMixin extends Button {
    @Shadow private TabButton.Style style;
    @Shadow private @Nullable Icon icon;
    @Shadow private @Nullable ItemStack item;
    @Shadow private boolean selected;

    protected GuiTabButtonMixin(int x, int y, int width, int height, Component message, OnPress action, CreateNarration narration) {
        super(x, y, width, height, message, action, narration);
    }

    /* 页签沿用原事件与提示，采用新版边框和图标位置。 */
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true, remap = true)
    private void ae2bc$renderModernTab(GuiGraphics graphics, int mouseX, int mouseY, float tick, CallbackInfo callback) {
        if (!ModernGui.active()) {
            return;
        }
        callback.cancel();
        if (!this.visible) {
            return;
        }
        Icon background = switch (this.style) {
            case CORNER ->
                    this.isFocused() ? Icon.TAB_BUTTON_BACKGROUND_BORDERLESS_FOCUS : Icon.TAB_BUTTON_BACKGROUND_BORDERLESS;
            case BOX -> this.isFocused() ? Icon.TAB_BUTTON_BACKGROUND_FOCUS : Icon.TAB_BUTTON_BACKGROUND;
            case HORIZONTAL ->
                    this.isFocused() ? Icon.HORIZONTAL_TAB_FOCUS : this.selected ? Icon.HORIZONTAL_TAB_SELECTED : Icon.HORIZONTAL_TAB;
        };
        background.getBlitter().dest(this.getX(), this.getY()).blit(graphics);
        int offset = switch (this.style) {
            case CORNER -> 1;
            case BOX -> 2;
            case HORIZONTAL -> 3;
        };
        if (this.item != null && this.style != TabButton.Style.HORIZONTAL) {
            ModernGui.BACK.copy().dest(this.getX() + offset, this.getY() + offset - 1).blit(graphics);
        } else if (this.icon != null) {
            this.icon.getBlitter().dest(this.getX() + offset, this.getY() + offset - 1).blit(graphics);
        } else if (this.item != null) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, -1, 100);
            graphics.renderItem(this.item, this.getX() + offset, this.getY() + offset);
            graphics.renderItemDecorations(Minecraft.getInstance().font, this.item, this.getX() + offset, this.getY() + offset);
            graphics.pose().popPose();
        }
    }
}
