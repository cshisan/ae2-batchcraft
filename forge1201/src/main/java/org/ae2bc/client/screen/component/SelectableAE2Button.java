package org.ae2bc.client.screen.component;

import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

@Setter
@Getter
public class SelectableAE2Button extends ScrollingAE2Button {
    private boolean selected;

    public SelectableAE2Button(Component message, Runnable onPress) {
        super(message, button -> onPress.run());
    }

    @Override
    protected boolean isHighlighted() {
        return this.selected || this.isHovered();
    }

    @Override
    public void renderString(GuiGraphics graphics, Font font, int ignoredColor) {
        int color;
        if (!this.active) {
            color = this.selected ? 0xFFF2F2F2 : 0xFF413F54;
        } else if (this.selected || this.isHovered()) {
            color = 0xFF517497;
        } else {
            color = 0xFFF2F2F2;
        }
        int offset = !this.active ? -1 : this.isHighlighted() ? 0 : 1;
        int textY = this.getY() + (this.getHeight() - font.lineHeight) / 2 + 1 - offset;
        color = color & 0xFFFFFF | (int) Math.ceil(this.alpha * 255) << 24;
        this.renderLabel(graphics, font, 2, color, textY);
    }
}
