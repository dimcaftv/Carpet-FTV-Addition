package dimcaftv.carpet_ftv_addition.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.CompletableFuture;

@Mixin(ChunkHolder.class)
public interface ChunkHolderAccessor {
    @Accessor("fullChunkFuture")
    void setFullChunkFuture(CompletableFuture<ChunkResult<LevelChunk>> future);

    @Accessor("tickingChunkFuture")
    void setTickingChunkFuture(CompletableFuture<ChunkResult<LevelChunk>> future);

    @Accessor("entityTickingChunkFuture")
    void setEntityTickingChunkFuture(CompletableFuture<ChunkResult<LevelChunk>> future);
}
