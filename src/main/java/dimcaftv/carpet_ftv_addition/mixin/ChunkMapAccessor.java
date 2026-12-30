package dimcaftv.carpet_ftv_addition.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {
    @Invoker("createEmptyChunk")
    ChunkAccess callCreateEmptyChunk(ChunkPos pos);

    @Invoker("getVisibleChunkIfPresent")
    ChunkHolder callGetVisibleChunkIfPresent(long key);

    @Invoker("setChunkUnsaved")
    void callSetChunkUnsaved(ChunkPos pos);
}
