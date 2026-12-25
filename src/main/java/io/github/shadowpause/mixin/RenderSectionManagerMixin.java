package io.github.shadowpause.mixin;

import io.github.shadowpause.ShadowPause;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.data.BuiltSectionInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class RenderSectionManagerMixin {
    @Inject(method = "updateSectionInfo", at = @At("HEAD"))
    private void shadowpause$sectionChanged(RenderSection section, BuiltSectionInfo sectionInfo,
                                            CallbackInfoReturnable<Integer> info) {
        ShadowPause.sectionChanged(section.getChunkX(), section.getChunkY(), section.getChunkZ());
    }
}
