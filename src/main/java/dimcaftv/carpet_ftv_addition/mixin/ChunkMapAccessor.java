package dimcaftv.carpet_ftv_addition.mixin;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {
    @Invoker("createEmptyChunk")
    ChunkAccess callCreateEmptyChunk(ChunkPos pos);

    @Invoker("getVisibleChunkIfPresent")
    ChunkHolder callGetVisibleChunkIfPresent(long key);

    @Accessor("updatingChunkMap")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> getUpdatingChunkMap();

    @Accessor("visibleChunkMap")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> getVisibleChunkMap();

    @Accessor("pendingUnloads")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> getPendingUnloads();

    @Accessor("toDrop")
    LongSet getToDrop();

    @Accessor("chunkTypeCache")
    Long2ByteMap getChunkTypeCache();

    @Accessor("nextChunkSaveTime")
    Long2LongMap getNextChunkSaveTime();

    @Accessor("chunksToEagerlySave")
    LongSet getChunksToEagerlySave();

    @Invoker("updateChunkScheduling")
    ChunkHolder callUpdateChunkScheduling(long key, int newLevel, ChunkHolder holder, int oldLevel);

    @Invoker("setChunkUnsaved")
    void callSetChunkUnsaved(ChunkPos pos);
}
