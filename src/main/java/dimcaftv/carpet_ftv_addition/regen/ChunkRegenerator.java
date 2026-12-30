package dimcaftv.carpet_ftv_addition.regen;

import dimcaftv.carpet_ftv_addition.CarpetFTVAddition;
import dimcaftv.carpet_ftv_addition.mixin.ChunkMapAccessor;
import dimcaftv.carpet_ftv_addition.mixin.EntityStorageAccessor;
import dimcaftv.carpet_ftv_addition.mixin.PersistentEntitySectionManagerAccessor;
import dimcaftv.carpet_ftv_addition.mixin.ServerLevelAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.*;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ChunkRegenerator {
    public static final int LIVE_COPY_BAND_HEIGHT = 1024;
    // c2me turns vanilla async generation executors into direct (inline) executors; doing the
    // generator calls on our own pool keeps them off the server thread in that case too.
    private static final ExecutorService GEN_EXECUTOR = Executors.newFixedThreadPool(
            Math.max(1, Runtime.getRuntime().availableProcessors() / 2),
            runnable -> {
                Thread thread = new Thread(runnable, "carpet_ftv_addition-regen");
                thread.setDaemon(true);
                return thread;
            });

    private ChunkRegenerator() {
    }

    public static ProtoChunk createEmptyProto(ServerLevel level, ChunkPos pos) {
        return (ProtoChunk) ((ChunkMapAccessor) (Object) level.getChunkSource().chunkMap).callCreateEmptyChunk(pos);
    }

    public static CompletableFuture<ChunkAccess> startBiomesThenNoise(
            ChunkGenerator generator,
            RandomState randomState,
            StructureManager structureManager,
            ProtoChunk fresh
    ) {
        return CompletableFuture.supplyAsync(() -> null, GEN_EXECUTOR)
                .thenCompose(ignored -> generator.createBiomes(randomState, Blender.empty(), structureManager, fresh))
                .thenCompose(ignored -> generator.fillFromNoise(Blender.empty(), randomState, structureManager, fresh))
                .thenApply(chunk -> {
                    fresh.setPersistedStatus(ChunkStatus.NOISE);
                    return chunk;
                });
    }

    private static int haloChunkRadiusForStep(ChunkStep step) {
        int r = Math.max(1, step.blockStateWriteRadius());
        r = Math.max(r, step.accumulatedDependencies().getRadius());
        r = Math.max(r, step.directDependencies().getRadius());
        r = Math.max(r, step.getAccumulatedRadiusOf(ChunkStatus.NOISE));
        r = Math.max(r, step.getAccumulatedRadiusOf(ChunkStatus.SURFACE));
        r = Math.max(r, step.getAccumulatedRadiusOf(ChunkStatus.CARVERS));
        return r;
    }

    public static int worldGenHaloChunkRadius() {
        ChunkStep featuresStep = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES);
        return haloChunkRadiusForStep(featuresStep);
    }

    public static CompletableFuture<Map<Long, ProtoChunk>> startNeighborPlaceholdersBiomesNoise(
            ServerLevel level,
            ChunkPos center,
            ChunkGenerator generator,
            RandomState randomState,
            StructureManager structureManager
    ) {
        int r = worldGenHaloChunkRadius();
        ServerChunkCache chunkSource = level.getChunkSource();

        List<CompletableFuture<?>> pending = new ArrayList<>();
        Map<Long, ProtoChunk> out = new HashMap<>();

        for (int dzx = -r; dzx <= r; dzx++) {
            for (int dzz = -r; dzz <= r; dzz++) {
                int gx = center.x + dzx;
                int gz = center.z + dzz;
                if (gx == center.x && gz == center.z) {
                    continue;
                }
                if (chunkSource.getChunkNow(gx, gz) != null) {
                    continue;
                }
                ChunkPos cp = new ChunkPos(gx, gz);
                ProtoChunk placeholder = createEmptyProto(level, cp);
                long key = ChunkPos.asLong(gx, gz);
                out.put(key, placeholder);
                pending.add(startBiomesThenNoise(generator, randomState, structureManager, placeholder));
            }
        }

        if (pending.isEmpty()) {
            return CompletableFuture.completedFuture(Collections.emptyMap());
        }

        CompletableFuture<?>[] array = pending.toArray(new CompletableFuture<?>[0]);
        return CompletableFuture.allOf(array).thenApply(ignored -> {
            for (ProtoChunk placeholder : out.values()) {
                placeholder.setPersistedStatus(ChunkStatus.NOISE);
            }
            return out;
        });
    }

    public static void applyPostNoiseWorldGen(
            ServerLevel level,
            ChunkPos pos,
            ProtoChunk withNoise,
            ChunkGenerator generator,
            RandomState randomState,
            StructureManager structureManager,
            Map<Long, ProtoChunk> neighborNoise
    ) {
        ServerChunkCache chunkSource = level.getChunkSource();
        int r = worldGenHaloChunkRadius();
        Map<Long, ProtoChunk> neighbors = neighborNoise != null ? neighborNoise : Map.of();

        withNoise.setPersistedStatus(ChunkStatus.NOISE);

        StaticCache2D<GenerationChunkHolder> cache = StaticCache2D.create(pos.x, pos.z, r, (gx, gz) -> {
            ChunkPos cp = new ChunkPos(gx, gz);
            if (gx == pos.x && gz == pos.z) {
                return new StaticChunkHolder(cp, withNoise);
            }
            LevelChunk neighbor = chunkSource.getChunkNow(gx, gz);
            if (neighbor != null) {
                // Wrapped as ProtoChunk so c2me-style casts to its ProtoChunkExtension still work,
                // while writes still land in the live neighbor chunk.
                return new StaticChunkHolder(cp, new ImposterProtoChunk(neighbor, true));
            }
            long key = ChunkPos.asLong(gx, gz);
            ProtoChunk placeholder = neighbors.get(key);
            if (placeholder == null) {
                CarpetFTVAddition.LOGGER.debug("Prepared neighbor unloaded at {},{}; using empty proto", gx, gz);
                placeholder = createEmptyProto(level, cp);
            }
            placeholder.setPersistedStatus(ChunkStatus.CARVERS);
            return new StaticChunkHolder(cp, placeholder);
        });

        ChunkStep featuresStep = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES);
        WorldGenRegion region = new WorldGenRegion(level, cache, featuresStep, withNoise);
        StructureManager scopedStructures = structureManager.forWorldGenRegion(region);

        generator.buildSurface(region, scopedStructures, randomState, withNoise);
        withNoise.setPersistedStatus(ChunkStatus.SURFACE);

        generator.applyCarvers(region, level.getSeed(), randomState, region.getBiomeManager(), scopedStructures, withNoise);
        withNoise.setPersistedStatus(ChunkStatus.CARVERS);

        generator.applyBiomeDecoration(region, withNoise, scopedStructures);
        withNoise.setPersistedStatus(ChunkStatus.FEATURES);

        for (ProtoChunk placeholder : neighbors.values()) {
            placeholder.setPersistedStatus(ChunkStatus.FEATURES);
        }
    }

    public static void applyFullPostNoiseWorldGen(
            ServerLevel level,
            ChunkPos pos,
            ProtoChunk withNoise,
            ChunkGenerator generator,
            RandomState randomState,
            StructureManager structureManager,
            Map<Long, ProtoChunk> neighborNoise
    ) {
        ServerChunkCache chunkSource = level.getChunkSource();
        int r = worldGenHaloChunkRadius();
        Map<Long, ProtoChunk> neighbors = neighborNoise != null ? neighborNoise : Map.of();

        withNoise.setPersistedStatus(ChunkStatus.NOISE);

        StaticCache2D<GenerationChunkHolder> cache = StaticCache2D.create(pos.x, pos.z, r, (gx, gz) -> {
            ChunkPos cp = new ChunkPos(gx, gz);
            if (gx == pos.x && gz == pos.z) {
                return new StaticChunkHolder(cp, withNoise);
            }
            LevelChunk neighbor = chunkSource.getChunkNow(gx, gz);
            if (neighbor != null) {
                return new StaticChunkHolder(cp, new ImposterProtoChunk(neighbor, true));
            }
            long key = ChunkPos.asLong(gx, gz);
            ProtoChunk placeholder = neighbors.get(key);
            if (placeholder == null) {
                CarpetFTVAddition.LOGGER.debug("Prepared neighbor unloaded at {},{}; using empty proto", gx, gz);
                placeholder = createEmptyProto(level, cp);
            }
            placeholder.setPersistedStatus(ChunkStatus.CARVERS);
            return new StaticChunkHolder(cp, placeholder);
        });

        ChunkStep featuresStep = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES);
        WorldGenRegion region = new WorldGenRegion(level, cache, featuresStep, withNoise);
        StructureManager scopedStructures = structureManager.forWorldGenRegion(region);

        if (level.getServer().getWorldData().worldGenOptions().generateStructures()) {
            generator.createStructures(
                    level.registryAccess(),
                    chunkSource.getGeneratorState(),
                    level.structureManager(),
                    withNoise,
                    level.getStructureManager(),
                    level.dimension());
        }
        generator.createReferences(region, scopedStructures, withNoise);

        generator.buildSurface(region, scopedStructures, randomState, withNoise);
        withNoise.setPersistedStatus(ChunkStatus.SURFACE);

        generator.applyCarvers(region, level.getSeed(), randomState, region.getBiomeManager(), scopedStructures, withNoise);
        withNoise.setPersistedStatus(ChunkStatus.CARVERS);

        generator.applyBiomeDecoration(region, withNoise, scopedStructures);
        withNoise.setPersistedStatus(ChunkStatus.FEATURES);

        for (ProtoChunk placeholder : neighbors.values()) {
            placeholder.setPersistedStatus(ChunkStatus.FEATURES);
        }
    }

    public static boolean applyNoiseToLiveChunkBand(
            ServerLevel level,
            ChunkPos pos,
            ChunkAccess withNoise,
            int yInclusiveStart,
            int yExclusiveEnd
    ) {
        int cx = pos.x;
        int cz = pos.z;
        LevelChunk live = level.getChunk(cx, cz);

        int minY = level.dimensionType().minY();
        int maxY = minY + level.dimensionType().height();
        int y0 = Math.max(yInclusiveStart, minY);
        int y1 = Math.min(yExclusiveEnd, maxY);

        BlockPos.MutableBlockPos mut = new BlockPos.MutableBlockPos();
        for (int y = y0; y < y1; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int wx = (cx << 4) + x;
                    int wz = (cz << 4) + z;
                    mut.set(wx, y, wz);
                    BlockState newState = withNoise.getBlockState(mut);
                    BlockState oldState = live.getBlockState(mut);
                    if (newState == oldState) {
                        continue;
                    }
                    level.setBlock(mut, newState, Block.UPDATE_ALL);
                }
            }
        }

        return y1 < maxY;
    }

    public static void broadcastRegeneratedChunk(ServerLevel level, ChunkPos pos) {
        pushRegeneratedChunkToClients(level, pos.x, pos.z);
        pushRegeneratedChunkToClients(level, pos.x + 1, pos.z);
        pushRegeneratedChunkToClients(level, pos.x - 1, pos.z);
        pushRegeneratedChunkToClients(level, pos.x, pos.z + 1);
        pushRegeneratedChunkToClients(level, pos.x, pos.z - 1);
    }

    private static void pushRegeneratedChunkToClients(ServerLevel level, int cx, int cz) {
        LevelChunk live = level.getChunkSource().getChunkNow(cx, cz);
        if (live == null) {
            return;
        }
        ChunkMap chunkMap = level.getChunkSource().chunkMap;

        int minY = level.dimensionType().minY();
        int maxY = minY + level.dimensionType().height() - 1;
        int minSec = SectionPos.blockToSectionCoord(minY);
        int maxSec = SectionPos.blockToSectionCoord(maxY);
        int sectionSpan = maxSec - minSec + 1;
        BitSet skyMask = new BitSet(sectionSpan);
        BitSet blockMask = new BitSet(sectionSpan);
        skyMask.set(0, sectionSpan, true);
        blockMask.set(0, sectionSpan, true);

        ClientboundLevelChunkWithLightPacket packet = new ClientboundLevelChunkWithLightPacket(
                live, level.getChunkSource().getLightEngine(), skyMask, blockMask);

        for (ServerPlayer player : level.players()) {
            if (chunkMap.isChunkTracked(player, cx, cz)) {
                player.connection.send(packet);
            }
        }

        long chunkKey = ChunkPos.asLong(cx, cz);
        ChunkHolder holder = ((ChunkMapAccessor) (Object) chunkMap).callGetVisibleChunkIfPresent(chunkKey);
        if (holder == null) {
            holder = chunkMap.getUpdatingChunkIfPresent(chunkKey);
        }
        if (holder != null) {
            holder.broadcastChanges(live);
        }
    }

    public static void clearChunkBeforeRegen(ServerLevel level, ChunkPos pos) {
        PersistentEntitySectionManager<Entity> entityManager =
                ((ServerLevelAccessor) (Object) level).getEntityManager();
        entityManager.processPendingLoads();
        List<Entity> entities = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof ServerPlayer) && entity.chunkPosition().equals(pos)) {
                entities.add(entity);
            }
        }
        for (Entity entity : entities) {
            entity.discard();
        }

        PoiManager poiManager = level.getChunkSource().getPoiManager();
        List<BlockPos> poiPositions = poiManager.getInChunk(poiType -> true, pos, PoiManager.Occupancy.ANY)
                .map(PoiRecord::getPos)
                .toList();
        for (BlockPos poiPos : poiPositions) {
            poiManager.remove(poiPos);
        }
        poiManager.flush(pos);

        clearEntityStorage(entityManager, pos);
    }

    public static void clearEntityStorageData(ServerLevel level, ChunkPos pos) {
        PersistentEntitySectionManager<Entity> entityManager =
                ((ServerLevelAccessor) (Object) level).getEntityManager();
        clearEntityStorage(entityManager, pos);
    }

    private static void clearEntityStorage(PersistentEntitySectionManager<Entity> entityManager, ChunkPos pos) {
        PersistentEntitySectionManagerAccessor managerAccessor =
                (PersistentEntitySectionManagerAccessor) (Object) entityManager;
        EntityPersistentStorage<?> storage = managerAccessor.getPermanentStorage();
        if (storage instanceof EntityStorageAccessor entityStorageAccessor) {
            SimpleRegionStorage simpleRegionStorage = entityStorageAccessor.getSimpleRegionStorage();
            simpleRegionStorage.write(pos, (CompoundTag) null).join();
        }
    }
}
