package net.z2six.betterspyglass.mixin.client;

import net.z2six.betterspyglass.stream.SpyglassClientRenderState;
import net.z2six.betterspyglass.stream.SpyglassDebugFileLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientChunkCache$Storage")
public abstract class ClientChunkCacheStorageMixin {
    @Inject(method = "inRange", at = @At("HEAD"), cancellable = true)
    private void betterSpyglass$allowScopedViewportChunks(int x, int z, CallbackInfoReturnable<Boolean> callbackInfo) {
        if (!SpyglassClientRenderState.isChunkInScopedViewport(x, z)) {
            return;
        }

        SpyglassDebugFileLog.logRuntimeThrottled(
            "storage-in-range-override",
            "BetterSpyglass Runtime | storage inRange override active",
            1_000L
        );
        callbackInfo.setReturnValue(true);
    }
}
