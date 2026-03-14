package net.z2six.betterspyglass.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.z2six.betterspyglass.stream.SpyglassClientRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SectionOcclusionGraph.class)
public abstract class SectionOcclusionGraphMixin {
    @ModifyVariable(method = "update", at = @At("STORE"), ordinal = 0)
    private Vec3 betterSpyglass$useScopedGraphOrigin(Vec3 graphOrigin) {
        return SpyglassClientRenderState.getScopedGraphOrigin(graphOrigin);
    }

    @Redirect(
        method = "initializeQueueForFullUpdate",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getBlockPosition()Lnet/minecraft/core/BlockPos;")
    )
    private BlockPos betterSpyglass$useScopedBlockPosition(Camera camera) {
        return SpyglassClientRenderState.getScopedBlockPos(camera.getBlockPosition());
    }
}
