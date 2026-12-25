package io.github.shadowpause.mixin;

import io.github.shadowpause.OpaqueTarget;
import io.github.shadowpause.ShadowPause;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.targets.RenderFramebuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ShadowRenderTargets.class, remap = false)
public abstract class ShadowRenderTargetsMixin implements OpaqueTarget {
    @Shadow
    @Final
    private RenderFramebuffer noTranslucentsDestFb;

    @Override
    public RenderFramebuffer shadowpause$opaqueTarget() {
        return this.noTranslucentsDestFb;
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void shadowpause$release(CallbackInfo info) {
        ShadowPause.targetsDeleted((ShadowRenderTargets) (Object) this);
    }
}
