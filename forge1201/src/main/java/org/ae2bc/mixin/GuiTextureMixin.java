package org.ae2bc.mixin;

import appeng.client.gui.style.Blitter;
import net.minecraft.resources.ResourceLocation;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = Blitter.class, remap = false)
public abstract class GuiTextureMixin {
    /* 在绘制时选择独立新版素材，保留原生 Blitter 的裁切与缩放规则。 */
    @ModifyArg(method = "blit", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderTexture(ILnet/minecraft/resources/ResourceLocation;)V"), index = 1)
    private ResourceLocation ae2bc$modernTexture(ResourceLocation texture) {
        return ModernGui.resolveTexture(texture);
    }
}
