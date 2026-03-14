package net.z2six.betterspyglass.stream;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

final class BetterSpyglassChunkTrackingView implements ChunkTrackingView {
    private final ChunkTrackingView baseView;
    private final LongSet extraChunks;

    BetterSpyglassChunkTrackingView(ChunkTrackingView baseView, LongSet extraChunks) {
        this.baseView = baseView;
        this.extraChunks = new LongOpenHashSet(extraChunks);
    }

    ChunkTrackingView baseView() {
        return this.baseView;
    }

    @Override
    public boolean contains(int x, int z, boolean includeOuterChunksAdjacentToViewBorder) {
        return this.baseView.contains(x, z, includeOuterChunksAdjacentToViewBorder) || this.extraChunks.contains(ChunkPos.asLong(x, z));
    }

    @Override
    public void forEach(Consumer<ChunkPos> action) {
        this.baseView.forEach(action);

        LongIterator iterator = this.extraChunks.iterator();
        while (iterator.hasNext()) {
            ChunkPos chunkPos = new ChunkPos(iterator.nextLong());
            if (!this.baseView.contains(chunkPos)) {
                action.accept(chunkPos);
            }
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }

        if (!(other instanceof BetterSpyglassChunkTrackingView that)) {
            return false;
        }

        return this.baseView.equals(that.baseView) && this.extraChunks.equals(that.extraChunks);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.baseView, this.extraChunks);
    }
}
