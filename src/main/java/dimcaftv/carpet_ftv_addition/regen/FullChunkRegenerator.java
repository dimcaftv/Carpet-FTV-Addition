package dimcaftv.carpet_ftv_addition.regen;

import dimcaftv.carpet_ftv_addition.mixin.ChunkHolderAccessor;
import dimcaftv.carpet_ftv_addition.mixin.ChunkMapAccessor;
import dimcaftv.carpet_ftv_addition.mixin.ServerChunkCacheAccessor;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.TagValueInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class FullChunkRegenerator {
    private static final Logger LOGGER = LoggerFactory.getLogger("carpet_ftv_addition-regenfull");

    public interface Op {
        boolean tick();

        default void abort() {
        }
    }

    private FullChunkRegenerator() {
    }

    public static Op create(ServerLevel level, ChunkPos pos) {
        return new InPlaceOp(level, pos);
    }

    private static final class InPlaceOp implements Op {
        private final ServerLevel level;
        private final ChunkPos pos;
        private final ChunkGenerator generator;
        private final RandomState randomState;
        private final StructureManager structureManager;
        private boolean started;
        private CompletableFuture<ChunkAccess> chunkGenFuture;
        private CompletableFuture<Map<Long, ProtoChunk>> neighborPrepFuture;
        private int ticksWaiting;

        InPlaceOp(ServerLevel level, ChunkPos pos) {
            this.level = level;
            this.pos = pos;
            this.generator = level.getChunkSource().getGenerator();
            this.randomState = level.getChunkSource().randomState();
            this.structureManager = level.structureManager();
        }

        @Override
        public boolean tick() {
            if (!started) {
                if (level.getChunkSource().getChunkNow(pos.x, pos.z) == null) {
                    throw new IllegalStateException("Chunk " + pos + " is not loaded");
                }
                ProtoChunk fresh = ChunkRegenerator.createEmptyProto(level, pos);
                chunkGenFuture = ChunkRegenerator.startBiomesThenNoise(
                        generator, randomState, structureManager, fresh);
                started = true;
                ticksWaiting = 0;
                return false;
            }

            if (!chunkGenFuture.isDone()) {
                checkTimeout("generation");
                return false;
            }

            if (neighborPrepFuture == null) {
                neighborPrepFuture = ChunkRegenerator.startNeighborPlaceholdersBiomesNoise(
                        level, pos, generator, randomState, structureManager);
                ticksWaiting = 0;
                return false;
            }

            if (!neighborPrepFuture.isDone()) {
                checkTimeout("neighbor prep");
                return false;
            }

            ChunkAccess generated = chunkGenFuture.join();
            if (!(generated instanceof ProtoChunk fresh)) {
                throw new IllegalStateException("Generated chunk is not a proto chunk");
            }
            Map<Long, ProtoChunk> halo = neighborPrepFuture.join();
            ChunkRegenerator.applyFullPostNoiseWorldGen(
                    level, pos, fresh, generator, randomState, structureManager, halo);
            install(level, pos, fresh);
            return true;
        }

        private void checkTimeout(String phase) {
            ticksWaiting++;
            if (ticksWaiting > FullRegenScheduler.MAX_TICKS_WAITING) {
                if (chunkGenFuture != null) {
                    chunkGenFuture.cancel(false);
                }
                if (neighborPrepFuture != null) {
                    neighborPrepFuture.cancel(false);
                }
                throw new IllegalStateException("Timed out " + phase + " for chunk " + pos);
            }
        }

        @Override
        public void abort() {
            if (chunkGenFuture != null) {
                chunkGenFuture.cancel(false);
            }
            if (neighborPrepFuture != null) {
                neighborPrepFuture.cancel(false);
            }
        }
    }

    private static void install(ServerLevel level, ChunkPos pos, ProtoChunk fresh) {
        ServerChunkCache chunkSource = level.getChunkSource();
        ChunkMap chunkMap = chunkSource.chunkMap;
        long key = pos.toLong();
        LevelChunk oldChunk = chunkSource.getChunkNow(pos.x, pos.z);
        if (oldChunk == null) {
            throw new IllegalStateException("Chunk " + pos + " is not loaded");
        }
        ChunkHolder holder = chunkMap.getUpdatingChunkIfPresent(key);
        if (holder == null) {
            throw new IllegalStateException("Chunk holder missing for " + pos);
        }

        FullRegenTickingGuard.suppress(chunkMap.getDistanceManager(), key);
        try {
            ChunkRegenerator.clearChunkBeforeRegen(level, pos);

            LevelChunk newChunk = createLevelChunk(level, fresh);
            ChunkMapAccessor chunkMapAccessor = (ChunkMapAccessor) (Object) chunkMap;
            newChunk.setFullStatus(oldChunk::getFullStatus);
            newChunk.setUnsavedListener(chunkMapAccessor::callSetChunkUnsaved);

            oldChunk.setLoaded(false);
            level.unload(oldChunk);

            CompletableFuture<ChunkResult<LevelChunk>> completed =
                    CompletableFuture.completedFuture(ChunkResult.of(newChunk));
            ChunkHolderAccessor holderAccessor = (ChunkHolderAccessor) (Object) holder;
            holderAccessor.setFullChunkFuture(completed);
            holderAccessor.setTickingChunkFuture(completed);
            holderAccessor.setEntityTickingChunkFuture(completed);
            C2meFullRegen.swapChunk(holder, newChunk);
            ((ServerChunkCacheAccessor) (Object) chunkSource).callClearCache();

            newChunk.initializeLightSources();
            newChunk.runPostLoad();
            newChunk.setLoaded(true);
            newChunk.registerAllBlockEntitiesAfterLevelLoad();
            newChunk.registerTickContainerInLevel(level);
            newChunk.markUnsaved();

            PoiManager poiManager = chunkSource.getPoiManager();
            LevelChunkSection[] sections = newChunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                int sectionY = level.getSectionYFromSectionIndex(i);
                poiManager.checkConsistencyWithBlocks(SectionPos.of(pos, sectionY), sections[i]);
            }
            poiManager.flush(pos);

            ThreadedLevelLightEngine lightEngine = chunkSource.getLightEngine();
            lightEngine.setLightEnabled(pos, true);
            lightEngine.lightChunk(newChunk, false).exceptionally(t -> {
                LOGGER.error("Failed to relight chunk {}", pos, t);
                return null;
            });
            lightEngine.tryScheduleUpdate();

            ChunkRegenerator.broadcastRegeneratedChunk(level, pos);
        } finally {
            FullRegenTickingGuard.releaseAfter(chunkMap.getDistanceManager(), key);
        }
    }

    private static LevelChunk createLevelChunk(ServerLevel level, ProtoChunk fresh) {
        return new LevelChunk(level, fresh, chunk -> {
            try (ProblemReporter.ScopedCollector reporter =
                         new ProblemReporter.ScopedCollector(fresh.problemPath(), LOGGER)) {
                TagValueInput.ValueInputList entities = TagValueInput.create(
                        reporter, level.registryAccess(), fresh.getEntities());
                if (!entities.isEmpty()) {
                    level.addWorldGenChunkEntities(EntityType.loadEntitiesRecursive(
                            entities, level, EntitySpawnReason.LOAD));
                }
            }
        });
    }
}
