package org.ae2bc.mixin;

import appeng.client.gui.AEBaseScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = AEBaseScreen.class, remap = false)
public interface AEBaseScreenAccessor {
    @Invoker("switchToScreen")
    void ae2bc$switchToScreen(AEBaseScreen<?> screen);
}
