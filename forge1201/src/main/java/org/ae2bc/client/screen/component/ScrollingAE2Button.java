package org.ae2bc.client.screen.component;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

public class ScrollingAE2Button extends Button {
    public ScrollingAE2Button(Component message, Button.OnPress onPress) {
        super(0, 0, 0, 0, message, onPress, Button.DEFAULT_NARRATION);
        this.setTooltip(Tooltip.create(message));
    }

    @Override
    public void setMessage(Component message) {
        super.setMessage(message);
        this.setTooltip(Tooltip.create(message));
    }

    protected boolean isHighlighted() {
        return this.isHovered();
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.setColor(1, 1, 1, this.alpha);
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        ModernGui.button(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
                this.active, this.isHighlighted());
        graphics.setColor(1, 1, 1, 1);
        int color = !this.active ? 0x413F54 : this.isHighlighted() ? 0x517497 : 0xF2F2F2;
        this.renderString(graphics, Minecraft.getInstance().font, color | (int) Math.ceil(this.alpha * 255) << 24);
    }

    @Override
    public void renderString(GuiGraphics graphics, Font font, int color) {
        int offset = !this.active ? -1 : this.isHighlighted() ? 0 : 1;
        int textY = this.getY() + (this.getHeight() - font.lineHeight) / 2 + 1 - offset;
        this.renderLabel(graphics, font, 2, color, textY);
    }

    /* 超宽文字省略显示，完整文案通过悬浮提示查看。 */
    protected final void renderLabel(GuiGraphics graphics, Font font, int padding, int color, int textY) {
        int left = this.getX() + padding;
        int right = this.getX() + this.getWidth() - padding;
        int available = right - left;
        if (available <= 0) {
            return;
        }
        Component message = this.getMessage();
        int width = font.width(message);
        if (width > available) {
            int ellipsisWidth = font.width("...");
            if (ellipsisWidth < available) {
                int textWidth = available - ellipsisWidth;
                String head = font.plainSubstrByWidth(message.getString(), textWidth);
                message = Component.literal(head + "...");
            } else {
                message = Component.literal(font.plainSubstrByWidth(message.getString(), available));
            }
            width = font.width(message);
        }
        int textX = left + (available - width + 1) / 2;
        graphics.drawString(font, message, textX, textY, color, false);
    }
}
