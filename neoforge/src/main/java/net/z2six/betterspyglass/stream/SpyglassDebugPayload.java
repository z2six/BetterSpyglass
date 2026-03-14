package net.z2six.betterspyglass.stream;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.z2six.betterspyglass.Constants;

public record SpyglassDebugPayload(
    boolean active,
    boolean remoteViewportActive,
    int normalViewDistance,
    int extraRange,
    int chunkCacheRadius,
    int focusChunkX,
    int focusChunkZ,
    int scopedViewRadius,
    int aimBlockX,
    int aimBlockY,
    int aimBlockZ,
    double remoteCameraX,
    double remoteCameraY,
    double remoteCameraZ,
    List<String> lines
) implements CustomPacketPayload {
    private static final int MAX_DEBUG_LINES = 12;
    public static final Type<SpyglassDebugPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "spyglass_debug"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpyglassDebugPayload> STREAM_CODEC = StreamCodec.of(
        SpyglassDebugPayload::encode,
        SpyglassDebugPayload::decode
    );

    public SpyglassDebugPayload {
        lines = List.copyOf(lines);
    }

    private static SpyglassDebugPayload decode(RegistryFriendlyByteBuf buffer) {
        boolean active = buffer.readBoolean();
        boolean remoteViewportActive = buffer.readBoolean();
        int normalViewDistance = buffer.readVarInt();
        int extraRange = buffer.readVarInt();
        int chunkCacheRadius = buffer.readVarInt();
        int focusChunkX = buffer.readVarInt();
        int focusChunkZ = buffer.readVarInt();
        int scopedViewRadius = buffer.readVarInt();
        int aimBlockX = buffer.readVarInt();
        int aimBlockY = buffer.readVarInt();
        int aimBlockZ = buffer.readVarInt();
        double remoteCameraX = buffer.readDouble();
        double remoteCameraY = buffer.readDouble();
        double remoteCameraZ = buffer.readDouble();
        int lineCount = Math.min(buffer.readVarInt(), MAX_DEBUG_LINES);
        List<String> lines = new java.util.ArrayList<>(lineCount);
        for (int i = 0; i < lineCount; i++) {
            lines.add(buffer.readUtf(96));
        }

        return new SpyglassDebugPayload(
            active,
            remoteViewportActive,
            normalViewDistance,
            extraRange,
            chunkCacheRadius,
            focusChunkX,
            focusChunkZ,
            scopedViewRadius,
            aimBlockX,
            aimBlockY,
            aimBlockZ,
            remoteCameraX,
            remoteCameraY,
            remoteCameraZ,
            lines
        );
    }

    private static void encode(RegistryFriendlyByteBuf buffer, SpyglassDebugPayload payload) {
        buffer.writeBoolean(payload.active);
        buffer.writeBoolean(payload.remoteViewportActive);
        buffer.writeVarInt(payload.normalViewDistance);
        buffer.writeVarInt(payload.extraRange);
        buffer.writeVarInt(payload.chunkCacheRadius);
        buffer.writeVarInt(payload.focusChunkX);
        buffer.writeVarInt(payload.focusChunkZ);
        buffer.writeVarInt(payload.scopedViewRadius);
        buffer.writeVarInt(payload.aimBlockX);
        buffer.writeVarInt(payload.aimBlockY);
        buffer.writeVarInt(payload.aimBlockZ);
        buffer.writeDouble(payload.remoteCameraX);
        buffer.writeDouble(payload.remoteCameraY);
        buffer.writeDouble(payload.remoteCameraZ);
        buffer.writeVarInt(Math.min(payload.lines.size(), MAX_DEBUG_LINES));
        for (int i = 0; i < payload.lines.size() && i < MAX_DEBUG_LINES; i++) {
            buffer.writeUtf(payload.lines.get(i), 96);
        }
    }

    @Override
    public Type<SpyglassDebugPayload> type() {
        return TYPE;
    }
}
