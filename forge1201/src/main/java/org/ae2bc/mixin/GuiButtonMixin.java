package org.ae2bc.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractButton.class)
public abstract class GuiButtonMixin extends AbstractWidget {
    protected GuiButtonMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    /* 数量和优先级界面的原生按钮采用新版 AE2 绘制，保留按钮本身及其交互。 */
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void ae2bc$renderModernButton(GuiGraphics graphics, int mouseX, int mouseY, float tick, CallbackInfo callback) {
        if (!ModernGui.active()) {
            return;
        }
        callback.cancel();
        graphics.setColor(1, 1, 1, this.alpha);
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        ModernGui.button(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
                this.active, this.isHovered());
        graphics.setColor(1, 1, 1, 1);
        Font font = Minecraft.getInstance().font;
        int color = (!this.active ? 0x413F54 : this.isHovered() ? 0x517497 : 0xF2F2F2)
                | Mth.ceil(this.alpha * 255) << 24;
        int offset = !this.active ? -1 : this.isHovered() ? 0 : 1;
        int left = this.getX() + 2;
        int right = this.getX() + this.getWidth() - 2;
        int textWidth = font.width(this.getMessage());
        int textY = (this.getY() * 2 + this.getHeight() - 9) / 2 + 1;
        if (textWidth > right - left) {
            int overflow = textWidth - (right - left);
            double time = Util.getMillis() / 1000.0;
            double period = Math.max(overflow * 0.5, 3.0);
            double progress = Math.sin(Math.PI / 2 * Math.cos(Math.PI * 2 * time / period)) / 2 + 0.5;
            graphics.enableScissor(left, this.getY(), right, this.getY() + this.getHeight());
            graphics.drawString(font, this.getMessage(), left - (int) (progress * overflow), textY, color, false);
            graphics.disableScissor();
        } else {
            graphics.drawString(font, this.getMessage(), (left + right) / 2 - textWidth / 2, textY - offset, color, false);
        }
    }
}
