package dimcaftv.carpet_ftv_addition.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Set;

@Mixin(ServerChunkCache.class)
public interface ServerChunkCacheAccessor {
    @Invoker("runDistanceManagerUpdates")
    boolean callRunDistanceManagerUpdates();

    @Accessor("chunkHoldersToBroadcast")
    Set<ChunkHolder> getChunkHoldersToBroadcast();

    @Invoker("clearCache")
    void callClearCache();
}
