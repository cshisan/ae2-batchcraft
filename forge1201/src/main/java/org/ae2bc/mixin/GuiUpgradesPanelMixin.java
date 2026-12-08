package org.ae2bc.mixin;

import appeng.client.Point;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.UpgradesPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = UpgradesPanel.class, remap = false)
public abstract class GuiUpgradesPanelMixin {
    @Shadow @Final private static Blitter BACKGROUND;
    @Shadow private Point screenOrigin;
    @Shadow private int x;
    @Shadow private int y;

    /* 升级面板的边距、底边和白色槽位边框采用 1211 样式。 */
    @Inject(method = "drawSlot", at = @At("HEAD"), cancellable = true)
    private static void ae2bc$modernSlot(GuiGraphics graphics, int x, int y, boolean left, boolean top,
                                         boolean right, boolean bottom, CallbackInfo callback) {
        if (!ModernGui.active()) {
            return;
        }
        callback.cancel();
        GuiUpgradesPanelMixin.BACKGROUND.copy()
                .src(left ? 0 : 5, top ? 0 : 5, 18 + (left ? 5 : 0) + (right ? 5 : 0),
                        18 + (top ? 5 : 0) + (bottom ? 7 : 0))
                .dest(x - (left ? 5 : 0), y - (top ? 5 : 0)).blit(graphics);
    }

    @Shadow
    protected abstract int getUpgradeSlotCount();

    @ModifyConstant(method = {"getBounds", "addExclusionZones"}, constant = @Constant(intValue = 14))
    private int ae2bc$panelPadding(int padding) {
        return ModernGui.active() ? 10 : padding;
    }

    @ModifyConstant(method = "updateBeforeRender", constant = @Constant(intValue = 7, ordinal = 0))
    private int ae2bc$slotInset(int inset) {
        return ModernGui.active() ? 0 : inset;
    }

    @ModifyConstant(method = "updateBeforeRender", constant = @Constant(intValue = 7, ordinal = 1))
    private int ae2bc$slotTop(int inset) {
        return ModernGui.active() ? 5 : inset;
    }

    @ModifyConstant(method = "drawBackgroundLayer", constant = @Constant(intValue = 7))
    private int ae2bc$backgroundPadding(int padding) {
        return ModernGui.active() ? 5 : padding;
    }

    @Inject(method = "drawBackgroundLayer", at = @At("TAIL"))
    private void ae2bc$slotBorder(GuiGraphics graphics, Rect2i bounds, Point mouse, CallbackInfo callback) {
        int slots = this.getUpgradeSlotCount();
        if (ModernGui.active() && slots > 0) {
            int x = this.screenOrigin.getX() + this.x + 5;
            int y = this.screenOrigin.getY() + this.y + 5;
            graphics.hLine(x - 4, x + 11, y, 0xFFF2F2F2);
            graphics.hLine(x - 4, x + 11, y + 18 * slots - 1, 0xFFF2F2F2);
            graphics.vLine(x - 5, y - 1, y + 18 * slots, 0xFFF2F2F2);
            graphics.vLine(x + 12, y - 1, y + 18 * slots, 0xFFF2F2F2);
        }
    }
}
