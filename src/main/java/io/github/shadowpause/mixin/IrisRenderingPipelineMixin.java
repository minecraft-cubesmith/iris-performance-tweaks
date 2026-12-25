package io.github.shadowpause.mixin;

import io.github.shadowpause.ShadowPause;
import net.irisshaders.iris.helpers.OptionalBoolean;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.properties.PackShadowDirectives;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IrisRenderingPipeline.class, remap = false)
public abstract class IrisRenderingPipelineMixin {
    @Shadow
    private ShadowRenderTargets shadowRenderTargets;

    @Inject(method = "beginLevelRendering", at = @At("HEAD"))
    private void shadowpause$beginFrame(CallbackInfo info) {
        ShadowPause.beginFrame(this.shadowRenderTargets);
    }

    /** Iris does not clear the shadow map of packs that have shadows switched off. */
    @Redirect(method = "beginLevelRendering", at = @At(value = "INVOKE",
        target = "Lnet/irisshaders/iris/shaderpack/properties/PackShadowDirectives;"
            + "isShadowEnabled()Lnet/irisshaders/iris/helpers/OptionalBoolean;"))
    private OptionalBoolean shadowpause$keepMap(PackShadowDirectives directives) {
        return ShadowPause.isKeeping() ? OptionalBoolean.FALSE : directives.isShadowEnabled();
    }
}
