package net.z2six.betterspyglass.stream;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.z2six.betterspyglass.mixin.ChunkMapInvoker;

public final class BetterSpyglassChunkTracking {
    private static final Map<UUID, Integer> LAST_CLIENT_CHUNK_CACHE_RADII = new HashMap<>();
    private static final Map<UUID, Long> LAST_CLIENT_CHUNK_CACHE_CENTERS = new HashMap<>();

    private BetterSpyglassChunkTracking() {}

    public static ChunkTrackingView buildVanillaView(ServerPlayer player, int serverViewDistance) {
        return ChunkTrackingView.of(player.chunkPosition(), Mth.clamp(player.requestedViewDistance(), 2, serverViewDistance));
    }

    public static ChunkTrackingView extendView(ChunkTrackingView vanillaView, LongSet extraChunks) {
        return extraChunks.isEmpty() ? vanillaView : new BetterSpyglassChunkTrackingView(vanillaView, extraChunks);
    }

    public static void apply(ServerPlayer player, ChunkMap chunkMap, ChunkTrackingView newView) {
        ChunkTrackingView oldView = player.getChunkTrackingView();
        if (oldView.equals(newView)) {
            return;
        }

        ChunkTrackingView.difference(
            oldView,
            newView,
            chunkPos -> queueChunkIfReady(player, chunkMap, chunkPos),
            chunkPos -> player.connection.chunkSender.dropChunk(player, chunkPos)
        );
        player.setChunkTrackingView(newView);
    }

    public static void syncClientChunkCacheRadius(ServerPlayer player, int radius) {
        Integer previousRadius = LAST_CLIENT_CHUNK_CACHE_RADII.put(player.getUUID(), radius);
        if (previousRadius != null && previousRadius == radius) {
            return;
        }

        player.connection.send(new ClientboundSetChunkCacheRadiusPacket(radius));
    }

    public static void syncClientChunkCacheCenter(ServerPlayer player, ChunkPos center) {
        long packedCenter = center.toLong();
        Long previousCenter = LAST_CLIENT_CHUNK_CACHE_CENTERS.put(player.getUUID(), packedCenter);
        if (previousCenter != null && previousCenter == packedCenter) {
            return;
        }

        player.connection.send(new ClientboundSetChunkCacheCenterPacket(center.x, center.z));
    }

    public static void clearClientState(ServerPlayer player) {
        LAST_CLIENT_CHUNK_CACHE_RADII.remove(player.getUUID());
        LAST_CLIENT_CHUNK_CACHE_CENTERS.remove(player.getUUID());
    }

    public static void queueChunkIfReady(ServerPlayer player, ChunkMap chunkMap, ChunkPos chunkPos) {
        long packedChunkPos = chunkPos.toLong();
        if (player.connection.chunkSender.isPending(packedChunkPos)) {
            return;
        }

        if (chunkMap.getChunkToSend(packedChunkPos) != null) {
            ((ChunkMapInvoker) chunkMap).betterSpyglass$markChunkPendingToSend(player, chunkPos);
        }
    }

    public static boolean sendChunkNowIfReady(ServerPlayer player, ServerLevel level, ChunkMap chunkMap, ChunkPos chunkPos) {
        ChunkAccess chunkAccess = level.getChunkSource().getChunk(chunkPos.x, chunkPos.z, ChunkStatus.FULL, false);
        if (!(chunkAccess instanceof LevelChunk levelChunk)) {
            return false;
        }

        player.connection.send(
            levelChunk.getAuxLightManager(levelChunk.getPos()).sendLightDataTo(
                new ClientboundLevelChunkWithLightPacket(levelChunk, level.getLightEngine(), null, null)
            )
        );
        net.neoforged.neoforge.event.EventHooks.fireChunkSent(player, levelChunk, level);
        return true;
    }
}
