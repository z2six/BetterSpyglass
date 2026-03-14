package net.z2six.betterspyglass.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import net.z2six.betterspyglass.stream.SpyglassClientRenderState;
import net.z2six.betterspyglass.stream.SpyglassDebugFileLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {
    private static final long SUMMARY_INTERVAL_MILLIS = 1_000L;
    private static int lastLoggedRadius = -1;
    private static long lastLoggedCenter = Long.MIN_VALUE;
    private static int currentCenterX;
    private static int currentCenterZ;
    private static int currentRadius = -1;
    private static int rejectedFarChunkPackets;
    private static int acceptedFarChunkPackets;
    private static int lastCheckedChunkX;
    private static int lastCheckedChunkZ;
    private static boolean lastCheckedInRange = true;
    private static int lastPlayerChunkX;
    private static int lastPlayerChunkZ;
    private static int lastNormalViewDistance;
    private static long lastSummaryAtMillis;

    @Inject(method = "updateViewRadius", at = @At("TAIL"))
    private void betterSpyglass$logViewRadius(int radius, CallbackInfo callbackInfo) {
        currentRadius = radius;
        SpyglassClientRenderState.noteChunkCacheRadius(radius);
        if (radius != lastLoggedRadius) {
            SpyglassDebugFileLog.logRuntime("BetterSpyglass Runtime | client chunk cache radius -> " + radius);
            lastLoggedRadius = radius;
        }
    }

    @Inject(method = "updateViewCenter", at = @At("TAIL"))
    private void betterSpyglass$logViewCenter(int x, int z, CallbackInfo callbackInfo) {
        currentCenterX = x;
        currentCenterZ = z;
        SpyglassClientRenderState.noteChunkCacheCenter(x, z);
        long packedCenter = (((long)x) << 32) ^ (z & 0xFFFFFFFFL);
        if (packedCenter != lastLoggedCenter) {
            SpyglassDebugFileLog.logRuntime(
                "BetterSpyglass Runtime | client chunk cache center -> "
                    + x + "," + z
                    + " | radius=" + currentRadius
            );
            lastLoggedCenter = packedCenter;
        }
    }

    @Inject(method = "replaceWithPacketData", at = @At("HEAD"))
    private void betterSpyglass$logFarChunkAcceptCheck(
        int x,
        int z,
        net.minecraft.network.FriendlyByteBuf buffer,
        net.minecraft.nbt.CompoundTag heightmaps,
        java.util.function.Consumer<net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData.BlockEntityTagOutput> consumer,
        CallbackInfoReturnable<LevelChunk> callbackInfo
    ) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.isScoping()) {
            return;
        }

        int playerChunkX = minecraft.player.chunkPosition().x;
        int playerChunkZ = minecraft.player.chunkPosition().z;
        int normalViewDistance = minecraft.options.renderDistance().get();
        boolean inRange = Math.abs(x - currentCenterX) <= currentRadius && Math.abs(z - currentCenterZ) <= currentRadius;
        int distance = Math.max(Math.abs(x - playerChunkX), Math.abs(z - playerChunkZ));
        if (!inRange) {
            rejectedFarChunkPackets++;
            lastCheckedChunkX = x;
            lastCheckedChunkZ = z;
            lastCheckedInRange = false;
            lastPlayerChunkX = playerChunkX;
            lastPlayerChunkZ = playerChunkZ;
            lastNormalViewDistance = normalViewDistance;
            betterSpyglass$flushChunkSummary();
        } else if (distance > normalViewDistance) {
            lastCheckedChunkX = x;
            lastCheckedChunkZ = z;
            lastCheckedInRange = true;
            lastPlayerChunkX = playerChunkX;
            lastPlayerChunkZ = playerChunkZ;
            lastNormalViewDistance = normalViewDistance;
            betterSpyglass$flushChunkSummary();
        }
    }

    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void betterSpyglass$logFarChunkLoads(
        int x,
        int z,
        net.minecraft.network.FriendlyByteBuf buffer,
        net.minecraft.nbt.CompoundTag heightmaps,
        java.util.function.Consumer<net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData.BlockEntityTagOutput> consumer,
        CallbackInfoReturnable<LevelChunk> callbackInfo
    ) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.isScoping()) {
            return;
        }

        int playerChunkX = minecraft.player.chunkPosition().x;
        int playerChunkZ = minecraft.player.chunkPosition().z;
        int distance = Math.max(Math.abs(x - playerChunkX), Math.abs(z - playerChunkZ));
        int normalViewDistance = minecraft.options.renderDistance().get();
        if (distance > normalViewDistance && callbackInfo.getReturnValue() != null) {
            acceptedFarChunkPackets++;
            lastCheckedChunkX = x;
            lastCheckedChunkZ = z;
            lastCheckedInRange = true;
            lastPlayerChunkX = playerChunkX;
            lastPlayerChunkZ = playerChunkZ;
            lastNormalViewDistance = normalViewDistance;
            betterSpyglass$flushChunkSummary();
        }
    }

    private static void betterSpyglass$flushChunkSummary() {
        long now = System.currentTimeMillis();
        if (now - lastSummaryAtMillis < SUMMARY_INTERVAL_MILLIS) {
            return;
        }

        SpyglassDebugFileLog.logRuntime(
            "BetterSpyglass Runtime | chunk cache summary -> "
                + "center=" + currentCenterX + "," + currentCenterZ
                + " | radius=" + currentRadius
                + " | acceptedFar=" + acceptedFarChunkPackets
                + " | rejectedFar=" + rejectedFarChunkPackets
                + " | lastChunk=" + lastCheckedChunkX + "," + lastCheckedChunkZ
                + " | lastInRange=" + lastCheckedInRange
                + " | playerChunk=" + lastPlayerChunkX + "," + lastPlayerChunkZ
                + " | normalView=" + lastNormalViewDistance
        );
        acceptedFarChunkPackets = 0;
        rejectedFarChunkPackets = 0;
        lastSummaryAtMillis = now;
    }
}
