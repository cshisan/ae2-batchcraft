package org.ae2bc.mixin;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AECheckbox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = AECheckbox.class, remap = false)
public abstract class GuiCheckboxMixin extends AbstractButton {
    @Shadow @Final private ScreenStyle style;

    protected GuiCheckboxMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Shadow
    public abstract boolean isRadio();

    @Shadow
    public abstract boolean isSelected();

    /* 新版开关为 22×12，单选框仍为 14×14，不能沿用旧版图集裁切。 */
    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true, remap = true)
    private void ae2bc$renderModernCheckbox(GuiGraphics graphics, int mouseX, int mouseY, float tick, CallbackInfo callback) {
        if (!ModernGui.active()) {
            return;
        }
        callback.cancel();
        boolean hovered = this.isMouseOver(mouseX, mouseY);
        int x = this.isRadio() ? (hovered ? 42 : 28) : (hovered && !this.isFocused() ? 22 : 0);
        int y = this.isRadio() ? (this.isSelected() ? 14 : 0) : (this.isSelected() ? 40 : 28);
        if (!hovered) {
            this.setFocused(false);
        }
        Blitter.texture(ModernGui.texture("checkbox"), 64, 64)
                .src(x, y, this.isRadio() ? 14 : 22, this.isRadio() ? 14 : 12)
                .dest(this.getX(), this.getY()).opacity(this.active ? 1 : 0.5f).blit(graphics);
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = font.split(this.getMessage(), this.getWidth() - 22);
        int textY = this.getY() + (lines.size() <= 1 ? 4 : 1);
        int color = this.style.getColor(this.active ? PaletteColor.DEFAULT_TEXT_COLOR : PaletteColor.MUTED_TEXT_COLOR).toARGB();
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, line, this.getX() + (this.isRadio() ? 16 : 26), textY, color, false);
            textY += font.lineHeight;
        }
    }
}
