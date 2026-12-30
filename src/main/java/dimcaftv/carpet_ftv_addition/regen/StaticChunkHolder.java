package dimcaftv.carpet_ftv_addition.regen;

import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.concurrent.CompletableFuture;

/**
 * Minimal GenerationChunkHolder used only inside our WorldGenRegion. Unlike real ChunkHolders,
 * it never touches the server chunk system, so c2me's rewritten holders/futures are not involved.
 */
final class StaticChunkHolder extends GenerationChunkHolder {
    private final ChunkAccess chunk;

    StaticChunkHolder(ChunkPos pos, ChunkAccess chunk) {
        super(pos);
        this.chunk = chunk;
    }

    @Override
    public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus status) {
        return chunk;
    }

    @Override
    public ChunkAccess getChunkIfPresent(ChunkStatus status) {
        return chunk;
    }

    @Override
    public ChunkAccess getLatestChunk() {
        return chunk;
    }

    @Override
    public ChunkStatus getPersistedStatus() {
        return chunk.getPersistedStatus();
    }

    @Override
    protected void addSaveDependency(CompletableFuture<?> future) {
    }

    @Override
    public int getTicketLevel() {
        return 0;
    }

    @Override
    public int getQueueLevel() {
        return 0;
    }
}
