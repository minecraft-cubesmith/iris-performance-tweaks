package io.github.shadowpause.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.shadowpause.ShadowPause;
import net.irisshaders.iris.targets.RenderFramebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Iris picks the textures of a render pass itself, so the depth is replaced where it asks. */
@Mixin(value = RenderFramebuffer.class, remap = false)
public abstract class RenderFramebufferMixin {
    @Inject(method = "getDepthView", at = @At("HEAD"), cancellable = true)
    private void shadowpause$redirect(CallbackInfoReturnable<GpuTextureView> info) {
        RenderFramebuffer target = ShadowPause.redirectedDepth();
        if (target != null && target != (Object) this) {
            info.setReturnValue(target.getDepthView());
        }
    }
}
