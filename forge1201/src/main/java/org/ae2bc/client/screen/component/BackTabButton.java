package org.ae2bc.client.screen.component;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.TabButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public final class BackTabButton extends TabButton {
    public BackTabButton(Component message, OnPress onPress) {
        super((Icon) null, message, onPress);
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        if (this.visible) {
            int offset = switch (this.getStyle()) {
                case CORNER -> 1;
                case BOX -> 2;
                case HORIZONTAL -> 3;
            };
            ModernGui.BACK.copy().dest(this.getX() + offset, this.getY() + offset - 1).blit(graphics);
        }
    }
}
