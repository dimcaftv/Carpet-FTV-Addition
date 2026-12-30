package dimcaftv.carpet_ftv_addition.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;

@Mixin(DistanceManager.class)
public interface DistanceManagerAccessor {
    @Accessor("chunksToUpdateFutures")
    Set<ChunkHolder> getChunksToUpdateFutures();
}
