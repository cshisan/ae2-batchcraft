package org.ae2bc.mixin;

import appeng.thirdparty.fabric.MutableQuadViewImpl;
import appeng.thirdparty.fabric.QuadView;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/* AE2 15 的旋转桥接丢弃光照标志，保留原始面设置才能与新版模型一致。 */
@Mixin(value = MutableQuadViewImpl.class, remap = false)
public abstract class QuadLightingMixin implements QuadView {
    @Unique
    private boolean ae2bc$shade = true;
    @Unique
    private boolean ae2bc$ambientOcclusion = true;

    @Inject(method = "clear", at = @At("TAIL"))
    private void ae2bc$resetLighting(CallbackInfo callback) {
        this.ae2bc$shade = true;
        this.ae2bc$ambientOcclusion = true;
    }

    @Inject(method = "fromVanilla(Lnet/minecraft/client/renderer/block/model/BakedQuad;Lnet/minecraft/core/Direction;)Lappeng/thirdparty/fabric/MutableQuadViewImpl;", at = @At("TAIL"))
    private void ae2bc$readLighting(BakedQuad quad, Direction face, CallbackInfoReturnable<MutableQuadViewImpl> callback) {
        this.ae2bc$shade = quad.isShade();
        this.ae2bc$ambientOcclusion = quad.hasAmbientOcclusion();
    }

    /* 复用 AE2 顶点转换，仅补回旧桥接遗漏的两个光照属性。 */
    @Override
    public BakedQuad toBakedQuad(TextureAtlasSprite sprite) {
        int[] vertices = new int[QuadView.VANILLA_QUAD_STRIDE];
        this.toVanilla(vertices, 0);
        return new BakedQuad(vertices, this.colorIndex(), this.lightFace(), sprite,
                this.ae2bc$shade, this.ae2bc$ambientOcclusion);
    }
}
