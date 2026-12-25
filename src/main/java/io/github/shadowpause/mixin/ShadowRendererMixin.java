package io.github.shadowpause.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.shadowpause.OpaqueTarget;
import io.github.shadowpause.ShadowPause;
import io.github.shadowpause.ShadowPause.Pass;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.irisshaders.iris.mixin.LevelRendererAccessor;
import net.irisshaders.iris.mixinterface.ShadowRenderListAccess;
import net.irisshaders.iris.shadows.ShadowCompositeRenderer;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Splits the shadow pass of Iris into one for the terrain and one for entities. Both run
 * the original method, and the hooks leave out the part that does not belong to them.
 */
@Mixin(value = ShadowRenderer.class, remap = false)
public abstract class ShadowRendererMixin {
    @Unique
    private static final String SHADOWPAUSE$OWNER = "Lnet/irisshaders/iris/shadows/ShadowRenderer;";

    @Shadow
    @Final
    private ShadowRenderTargets targets;
    @Shadow
    @Final
    private float halfPlaneLength;
    @Shadow
    private boolean packHasVoxelization;

    @Unique
    private Operation<RenderPass> shadowpause$open;
    @Unique
    private Object[] shadowpause$openArguments;
    @Unique
    private Operation<Void> shadowpause$drawEntities;

    @WrapOperation(method = "renderShadows",
        at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/shadows/ShadowRenderer;renderShadowPass"))
    private void shadowpause$split(ShadowRenderer self, LevelRendererAccessor levelRenderer, Camera camera,
                                   CameraRenderState state, boolean wasActive, Operation<Void> original) {
        ShadowPause.draw(this.targets, this.halfPlaneLength, this.packHasVoxelization,
            () -> original.call(self, levelRenderer, camera, state, wasActive));
    }

    /** Not reached if Iris leaves early because the shadow distance is 0. */
    @Inject(method = "renderShadowPass", at = @At("TAIL"))
    private void shadowpause$finish(CallbackInfo info) {
        ShadowPause.finish();
    }

    @Inject(method = "createShadowModelView", at = @At("RETURN"))
    private static void shadowpause$oldMatrix(CallbackInfoReturnable<PoseStack> info) {
        if (ShadowPause.isKeeping()) {
            ShadowPause.moveMatrix(info.getReturnValue().last().pose());
        }
    }

    @ModifyExpressionValue(method = "createShadowFrustum", at = @At(value = "INVOKE",
        target = "Lnet/irisshaders/iris/uniforms/CapturedRenderingState;getGbufferProjection()Lorg/joml/Matrix4fc;"))
    private Matrix4fc shadowpause$widerView(Matrix4fc projection) {
        return ShadowPause.view(projection);
    }

    // What belongs to which pass

    @ModifyExpressionValue(method = "renderShadowPass", at = {
        @At(value = "FIELD", opcode = 180, target = SHADOWPAUSE$OWNER + "shouldRenderTerrain:Z"),
        @At(value = "FIELD", opcode = 180, target = SHADOWPAUSE$OWNER + "shouldRenderTranslucent:Z"),
        @At(value = "FIELD", opcode = 180, target = SHADOWPAUSE$OWNER + "shouldRenderBlockEntities:Z"),
        @At(value = "FIELD", opcode = 180, target = SHADOWPAUSE$OWNER + "shouldRenderLightBlockEntities:Z")})
    private boolean shadowpause$terrain(boolean value) {
        return value && ShadowPause.pass() != Pass.ENTITIES;
    }

    @ModifyExpressionValue(method = "renderShadowPass",
        at = @At(value = "FIELD", opcode = 180, target = SHADOWPAUSE$OWNER + "shouldRenderPlayer:Z"))
    private boolean shadowpause$player(boolean value) {
        return value && ShadowPause.pass() != Pass.TERRAIN;
    }

    @ModifyExpressionValue(method = "renderShadowPass",
        at = @At(value = "FIELD", opcode = 180, target = SHADOWPAUSE$OWNER + "shouldRenderEntities:Z"))
    private boolean shadowpause$entities(boolean value) {
        return value && (ShadowPause.pass() != Pass.TERRAIN || ShadowPause.savesDistantEntities());
    }

    // Entities need no list of visible chunks, so Sodium does not have to make one

    @WrapWithCondition(method = "renderShadowPass", at = {
        @At(value = "INVOKE", target = "Lnet/irisshaders/iris/mixinterface/ShadowRenderListAccess;"
            + "iris$beginShadowRenderListScope()V"),
        @At(value = "INVOKE", target = "Lnet/irisshaders/iris/mixinterface/ShadowRenderListAccess;"
            + "iris$endShadowRenderListScope()V")})
    private boolean shadowpause$scope(ShadowRenderListAccess access) {
        return ShadowPause.pass() != Pass.ENTITIES;
    }

    /** Outside of the scope above, this would make Sodium search the normal terrain again. */
    @WrapWithCondition(method = "renderShadowPass", at = @At(value = "INVOKE",
        target = "Lnet/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer;scheduleTerrainUpdate()V"))
    private boolean shadowpause$scheduleUpdate(SodiumWorldRenderer renderer) {
        return ShadowPause.pass() != Pass.ENTITIES;
    }

    @WrapWithCondition(method = "renderShadowPass", at = @At(value = "INVOKE",
        target = "Lnet/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer;setupTerrain"))
    private boolean shadowpause$setupTerrain(SodiumWorldRenderer renderer, Camera camera, Viewport viewport,
                                             FogParameters fog, boolean occlusion, boolean immediately, Matrix4f matrix) {
        return ShadowPause.pass() != Pass.ENTITIES;
    }

    @WrapWithCondition(method = "renderShadowPass", at = @At(value = "INVOKE",
        target = "Lnet/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer;prepareChunkRendering"))
    private boolean shadowpause$prepareChunks(SodiumWorldRenderer renderer, ChunkRenderMatrices matrices, double x,
                                              double y, double z) {
        return ShadowPause.pass() != Pass.ENTITIES;
    }

    /** Iris skips the check below for entities above and below the world. Here all need it. */
    @ModifyExpressionValue(method = "extractVisibleEntities",
        at = @At(value = "INVOKE", target = "isOutsideBuildHeight(I)Z"))
    private boolean shadowpause$outsideOfWorld(boolean value) {
        return value && ShadowPause.pass() == Pass.ORIGINAL;
    }

    /**
     * Distant entities belong to the saved map and close ones to the current frame. This
     * replaces the question whether the chunk is visible, because the game cannot answer it
     * without the list of chunks.
     */
    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiledAndVisible"))
    private boolean shadowpause$belongsToPass(LevelRenderer renderer, BlockPos position, long fade,
                                              Operation<Boolean> original) {
        if (ShadowPause.pass() == Pass.ORIGINAL) {
            return original.call(renderer, position, fade);
        }
        boolean close = ShadowPause.isClose(position.getX(), position.getY(), position.getZ());
        if (!close && ShadowPause.pass() == Pass.ENTITIES) {
            ShadowPause.distantEntity(position.getX(), position.getY(), position.getZ());
        }
        return close == (ShadowPause.pass() == Pass.ENTITIES);
    }

    // Depth textures. Number 1 has no translucent blocks, number 0 has everything. Light has
    // to pass both, so it is enough for a pack to find an entity in number 1.

    @WrapOperation(method = "renderShadowPass", at = @At(value = "INVOKE", ordinal = 1,
        target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;"
            + "Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;Lcom/mojang/renderpearl/api/textures/GpuTextureView;"
            + "Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)"
            + "Lcom/mojang/renderpearl/api/commands/RenderPass;"))
    private RenderPass shadowpause$openEntityPass(CommandEncoder encoder, Supplier<String> label, RenderPassLayout layout,
                                                  GpuTextureView color, Optional<?> clearColor, GpuTextureView depth,
                                                  OptionalDouble clearDepth, Operation<RenderPass> original) {
        if (ShadowPause.pass() == Pass.ENTITIES && ShadowPause.isDirect()) {
            if (ShadowPause.isKeeping()) {
                ShadowPause.MAPS.restoreOpaqueInPlace();
            }
            // Otherwise Iris has just made the same copy itself.
            ShadowPause.redirectDepth(((OpaqueTarget) this.targets).shadowpause$opaqueTarget());
            try {
                return original.call(encoder, label, layout, color, clearColor, depth, clearDepth);
            } finally {
                ShadowPause.redirectDepth(null);
            }
        }
        if (ShadowPause.pass() == Pass.ENTITIES) {
            ShadowPause.MAPS.restoreOpaque();
            this.shadowpause$open = original;
            this.shadowpause$openArguments = new Object[]{encoder, label, layout, color, clearColor, depth, clearDepth};
        }
        return original.call(encoder, label, layout, color, clearColor, depth, clearDepth);
    }

    @WrapOperation(method = "renderShadowPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures"))
    private void shadowpause$drawEntities(RenderPass renderPass, FeatureRenderDispatcher.PreparedFrame frame,
                                          Operation<Void> original) {
        this.shadowpause$drawEntities = original;
        original.call(renderPass, frame);
    }

    @WrapOperation(method = "renderShadowPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;close()V"))
    private void shadowpause$drawEntitiesAgain(FeatureRenderDispatcher.PreparedFrame frame, Operation<Void> original) {
        try {
            if (ShadowPause.pass() == Pass.ENTITIES && !ShadowPause.isDirect()) {
                this.targets.copyPreTranslucentDepth();
                if (ShadowPause.SETTINGS.translucentShadows) {
                    ShadowPause.MAPS.restoreAll();
                }
                if (ShadowPause.SETTINGS.translucentShadows && ShadowPause.SETTINGS.drawEntitiesTwice) {
                    RenderPass renderPass = this.shadowpause$open.call(this.shadowpause$openArguments);
                    try {
                        this.shadowpause$drawEntities.call(renderPass, frame);
                    } finally {
                        shadowpause$close(renderPass);
                    }
                }
            }
        } finally {
            this.shadowpause$open = null;
            this.shadowpause$openArguments = null;
            this.shadowpause$drawEntities = null;
            original.call(frame);
        }
    }

    @Inject(method = "copyPreTranslucentDepth", at = @At("HEAD"), cancellable = true)
    private void shadowpause$saveOpaque(CallbackInfo info) {
        if (ShadowPause.pass() == Pass.TERRAIN) {
            ShadowPause.MAPS.saveOpaque();
        } else if (ShadowPause.pass() == Pass.ENTITIES) {
            info.cancel();
        }
    }

    /** The colours belong to the terrain, so they stay the same as long as the map does. */
    @WrapWithCondition(method = "renderShadowPass", at = @At(value = "INVOKE",
        target = "Lnet/irisshaders/iris/shadows/ShadowCompositeRenderer;renderAll()V"))
    private boolean shadowpause$composite(ShadowCompositeRenderer renderer) {
        return ShadowPause.pass() != Pass.ENTITIES;
    }

    @Unique
    private static void shadowpause$close(Object resource) {
        try {
            ((AutoCloseable) resource).close();
        } catch (Exception exception) {
            throw new IllegalStateException("cannot finish the shadow pass", exception);
        }
    }
}
