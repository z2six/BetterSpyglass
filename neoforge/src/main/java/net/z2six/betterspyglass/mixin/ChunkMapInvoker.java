package net.z2six.betterspyglass.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface ChunkMapInvoker {
    @Invoker("markChunkPendingToSend")
    void betterSpyglass$markChunkPendingToSend(ServerPlayer player, ChunkPos chunkPos);
}
