package org.ae2bc.mixin;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.ScreenEvent;
import org.ae2bc.client.screen.Pp2mpPatternScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "invtweaks.events.ClientEvents", remap = false)
public abstract class InventoryTweaksMixin {
    /* 编码槽保留 AE2 的中键操作，玩家背包和其他界面仍使用原整理逻辑。 */
    @Inject(method = "onMouseButtonPressed", at = @At("HEAD"), cancellable = true)
    private static void ae2bc$preservePatternShortcuts(ScreenEvent.MouseButtonPressed.Pre event, CallbackInfo callback) {
        if (event.getScreen() instanceof Pp2mpPatternScreen screen
                && Minecraft.getInstance().options.keyPickItem.matchesMouse(event.getButton())
                && screen.getMenu().isProcessingPatternSlot(screen.getSlotUnderMouse())) {
            callback.cancel();
        }
    }
}
