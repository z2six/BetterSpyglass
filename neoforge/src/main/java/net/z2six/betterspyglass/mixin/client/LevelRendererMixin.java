package net.z2six.betterspyglass.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.ChunkPos;
import net.z2six.betterspyglass.stream.SpyglassClientRenderState;
import net.z2six.betterspyglass.stream.SpyglassDebugFileLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    private long betterSpyglass$lastLoggedScopedCenter = Long.MIN_VALUE;

    @Redirect(
        method = {"allChanged", "setupRender"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ViewArea;repositionCamera(DD)V")
    )
    private void betterSpyglass$redirectViewportCenter(ViewArea viewArea, double viewEntityX, double viewEntityZ) {
        ChunkPos focusChunk = SpyglassClientRenderState.getScopedFocusChunk();
        if (focusChunk == null) {
            viewArea.repositionCamera(viewEntityX, viewEntityZ);
            return;
        }

        double scopedCenterX = focusChunk.getMiddleBlockX();
        double scopedCenterZ = focusChunk.getMiddleBlockZ();
        viewArea.repositionCamera(scopedCenterX, scopedCenterZ);
    }

    @Inject(method = "setupRender", at = @At("HEAD"))
    private void betterSpyglass$logScopedViewportCenter(Camera camera, Frustum frustum, boolean hasCapturedFrustum, boolean isSpectator, CallbackInfo callbackInfo) {
        ChunkPos focusChunk = SpyglassClientRenderState.getScopedFocusChunk();
        long packedCenter = focusChunk == null ? Long.MIN_VALUE : focusChunk.toLong();
        if (packedCenter != this.betterSpyglass$lastLoggedScopedCenter) {
            if (focusChunk != null) {
                SpyglassDebugFileLog.logRuntime("BetterSpyglass Runtime | scoped section center -> " + focusChunk.x + "," + focusChunk.z);
            }
            this.betterSpyglass$lastLoggedScopedCenter = packedCenter;
        }
    }
}
