package net.z2six.betterspyglass.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.z2six.betterspyglass.stream.BetterSpyglassChunkTracking;
import net.z2six.betterspyglass.stream.SpyglassStreamManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow
    private int serverViewDistance;

    @Inject(method = "updateChunkTracking", at = @At("HEAD"), cancellable = true)
    private void betterSpyglass$applyScopedTracking(ServerPlayer player, CallbackInfo callbackInfo) {
        if (!SpyglassStreamManager.hasCustomTracking(player)) {
            return;
        }

        BetterSpyglassChunkTracking.syncClientChunkCacheRadius(player, SpyglassStreamManager.getClientChunkCacheRadius(player, this.serverViewDistance));
        BetterSpyglassChunkTracking.syncClientChunkCacheCenter(player, SpyglassStreamManager.getClientChunkCenter(player));
        ChunkTrackingView desiredView = SpyglassStreamManager.getTrackingView(player, this.serverViewDistance);
        BetterSpyglassChunkTracking.apply(player, (ChunkMap)(Object)this, desiredView);
        callbackInfo.cancel();
    }
}
