package org.ae2bc.mixin;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.AEBaseMenu;
import appeng.menu.slot.ResizableSlot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AEBaseScreen.class, remap = false)
public abstract class GuiScreenMixin extends AbstractContainerScreen<AEBaseMenu> {
    protected GuiScreenMixin(AEBaseMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static ScreenStyle ae2bc$modernStyle(ScreenStyle style, AEBaseMenu menu,
                                                 Inventory inventory, Component title, ScreenStyle originalStyle) {
        return ModernGui.modernStyle(menu, style);
    }

    @ModifyConstant(method = "drawOptionalSlotBackground", constant = @Constant(floatValue = 0.4f))
    private float ae2bc$disabledSlotOpacity(float opacity) {
        return ModernGui.owns((AEBaseScreen<?>) (Object) this) ? 0.2f : opacity;
    }

    /* 悬浮槽使用新版蓝色填充和浅色描边。 */
    @Inject(method = "renderCustomSlotHighlight", at = @At("HEAD"), cancellable = true)
    private void ae2bc$modernSlotHighlight(GuiGraphics graphics, int x, int y, int z, CallbackInfo callback) {
        if (!ModernGui.owns((AEBaseScreen<?>) (Object) this)) {
            return;
        }
        callback.cancel();
        int width = this.hoveredSlot instanceof ResizableSlot slot ? slot.getWidth() : 16;
        int height = this.hoveredSlot instanceof ResizableSlot slot ? slot.getHeight() : 16;
        graphics.hLine(x, x + width, y - 1, 0xFFDAFFFF);
        graphics.hLine(x - 1, x + width, y + height, 0xFFDAFFFF);
        graphics.vLine(x - 1, y - 2, y + height, 0xFFDAFFFF);
        graphics.vLine(x + width, y - 2, y + height, 0xFFDAFFFF);
        graphics.fillGradient(RenderType.guiOverlay(), x, y, x + width, y + height, 0x669CD3FF, 0x669CD3FF, z);
    }
}
