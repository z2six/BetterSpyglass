package net.z2six.betterspyglass.stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public final class SpyglassClientRenderState {
    private static final long MAX_STATE_AGE_MILLIS = 1_500L;
    private static int lastLoggedOverride = -1;
    private static boolean remoteViewportActive;
    private static ChunkPos focusChunk;
    private static int chunkCacheRadius = -1;
    private static BlockPos aimBlock;
    private static Vec3 remoteCameraPosition;
    private static long updatedAtMillis;

    private SpyglassClientRenderState() {}

    public static int getScopedRenderDistanceOverride() {
        if (!shouldUseRemoteCamera()) {
            return -1;
        }

        SpyglassDebugPayload payload = SpyglassDebugHudState.latest();
        int override = Math.max(payload.normalViewDistance(), Math.max(payload.scopedViewRadius() + 1, chunkCacheRadius));
        if (override != lastLoggedOverride) {
            SpyglassDebugFileLog.logRuntime("BetterSpyglass Runtime | effective render distance override -> " + override);
            lastLoggedOverride = override;
        }
        return override;
    }

    public static boolean isScopedStreamingActive() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }

        if (!minecraft.player.isScoping() || !minecraft.player.getUseItem().is(Items.SPYGLASS)) {
            return false;
        }

        return SpyglassDebugHudState.latest().active() && SpyglassDebugHudState.isFresh(MAX_STATE_AGE_MILLIS);
    }

    public static ChunkPos getScopedFocusChunk() {
        return shouldUseRemoteCamera() ? focusChunk : null;
    }

    public static SectionPos getScopedSectionCenter(SectionPos fallback) {
        return fallback;
    }

    public static BlockPos getScopedBlockPos(BlockPos fallback) {
        return fallback;
    }

    public static Vec3 getScopedGraphOrigin(Vec3 fallback) {
        return fallback;
    }

    public static int getScopedChunkCacheRadius() {
        if (!shouldUseRemoteCamera()) {
            return -1;
        }

        return Math.max(2, chunkCacheRadius);
    }

    public static boolean isChunkInScopedViewport(int chunkX, int chunkZ) {
        return false;
    }

    public static BlockPos getAimBlock() {
        return shouldUseRemoteCamera() ? aimBlock : null;
    }

    public static Vec3 getRemoteCameraPosition() {
        return shouldUseRemoteCamera() ? remoteCameraPosition : null;
    }

    public static boolean shouldUseRemoteCamera() {
        return isScopedStreamingActive() && remoteViewportActive && System.currentTimeMillis() - updatedAtMillis <= MAX_STATE_AGE_MILLIS;
    }

    public static void applyPayload(SpyglassDebugPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }

        remoteViewportActive = payload.active() && payload.remoteViewportActive();
        focusChunk = payload.active() ? new ChunkPos(payload.focusChunkX(), payload.focusChunkZ()) : null;
        chunkCacheRadius = payload.chunkCacheRadius();
        aimBlock = payload.aimBlockX() == Integer.MIN_VALUE
            ? null
            : new BlockPos(payload.aimBlockX(), payload.aimBlockY(), payload.aimBlockZ());
        remoteCameraPosition = remoteViewportActive && Double.isFinite(payload.remoteCameraX())
            ? new Vec3(payload.remoteCameraX(), payload.remoteCameraY(), payload.remoteCameraZ())
            : null;
        updatedAtMillis = System.currentTimeMillis();

        if (payload.active()) {
            SpyglassDebugFileLog.logRuntimeThrottled(
                "client-payload-active",
                "BetterSpyglass Runtime | payload active -> focus=" + payload.focusChunkX() + "," + payload.focusChunkZ()
                    + " | remoteViewport=" + payload.remoteViewportActive()
                    + " | renderDistance=" + payload.chunkCacheRadius(),
                250L
            );
        }
    }

    public static void noteChunkCacheRadius(int radius) {
        chunkCacheRadius = radius;
    }

    public static void noteChunkCacheCenter(int chunkX, int chunkZ) {
        if (!remoteViewportActive) {
            focusChunk = new ChunkPos(chunkX, chunkZ);
        }
    }
}
