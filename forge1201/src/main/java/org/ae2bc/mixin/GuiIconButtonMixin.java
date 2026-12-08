package org.ae2bc.mixin;

import appeng.client.gui.Icon;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.IconButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.client.screen.component.ModernGui;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IconButton.class, remap = false)
public abstract class GuiIconButtonMixin extends Button {
    protected GuiIconButtonMixin(int x, int y, int width, int height, Component message, OnPress action, CreateNarration narration) {
        super(x, y, width, height, message, action, narration);
    }

    @Shadow
    protected abstract @Nullable Icon getIcon();

    @Shadow
    protected abstract @Nullable Item getItemOverlay();

    @Shadow
    public abstract boolean isHalfSize();

    @Shadow
    public abstract boolean isDisableBackground();

    /* 原生 AE2 控件保留事件逻辑，按 1211 的按钮背景、偏移和悬浮状态绘制。 */
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true, remap = true)
    private void ae2bc$renderModernButton(GuiGraphics graphics, int mouseX, int mouseY, float tick, CallbackInfo callback) {
        if (!ModernGui.active()) {
            return;
        }
        callback.cancel();
        if (!this.visible) {
            return;
        }
        boolean half = this.isHalfSize();
        int offset = half ? 0 : 1 + (this.isHovered() ? 1 : 0);
        if (half) {
            this.setWidth(8);
            this.setHeight(8);
        }
        if (!this.isDisableBackground()) {
            Blitter background = ModernGui.toolbarBackground(this.isHovered(), this.isFocused());
            ModernGui.blit(graphics, background.dest(this.getX() - (half ? 0 : 1),
                    this.getY() + (half ? 0 : offset - 1)), half ? 10 : 2);
        }
        Item item = this.getItemOverlay();
        Icon icon = this.getIcon();
        if (item != null) {
            graphics.renderItem(new ItemStack(item), this.getX(), this.getY() + offset, 0, half ? 20 : 3);
        } else if (icon != null) {
            Blitter image = half ? ModernGui.smallIcon(icon) : icon.getBlitter();
            if (half && !this.active) {
                image.opacity(0.5f);
            }
            ModernGui.blit(graphics, image.dest(this.getX(), this.getY() + offset), half ? 20 : 3);
        }
    }
}
