package dimcaftv.carpet_ftv_addition.regen;

import dimcaftv.carpet_ftv_addition.CarpetFTVAddition;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class RegenScheduler {
    private static final int MAX_TICKS_WAITING = 7200;
    private static final Object LOCK = new Object();
    private static Job active;

    private RegenScheduler() {
    }

    public static int tryEnqueue(ServerLevel level, List<ChunkPos> chunks, ServerPlayer requester) {
        synchronized (LOCK) {
            if (active != null) {
                return -1;
            }
            if (chunks.isEmpty()) {
                return 0;
            }
            ServerChunkCache cache = level.getChunkSource();
            for (ChunkPos pos : chunks) {
                if (cache.getChunkNow(pos.x, pos.z) == null) {
                    throw new IllegalStateException("Chunk " + pos + " is not loaded");
                }
            }
            active = new Job(
                    level,
                    cache.getGenerator(),
                    cache.randomState(),
                    level.structureManager(),
                    List.copyOf(chunks),
                    requester);
            return chunks.size();
        }
    }

    public static void reset() {
        synchronized (LOCK) {
            active = null;
        }
    }

    public static void tick(MinecraftServer server) {
        Job job;
        synchronized (LOCK) {
            job = active;
        }
        if (job == null || job.level.getServer() != server) {
            return;
        }
        try {
            job.tick();
        } catch (Throwable t) {
            CarpetFTVAddition.LOGGER.error("Chunk regeneration job failed", t);
            job.notifyFailure(Component.literal("[regen] error: " + t.getMessage()));
            reset();
        }
    }

    private static final class Job {
        final ServerLevel level;
        final ChunkGenerator generator;
        final RandomState randomState;
        final StructureManager structureManager;
        final List<ChunkPos> chunks;
        final ServerPlayer requester;
        final long startedMs = System.currentTimeMillis();

        int idx;
        int ticksWaiting;
        CompletableFuture<ChunkAccess> chunkGenFuture;
        CompletableFuture<Map<Long, ProtoChunk>> neighborPrepFuture;

        boolean postNoisePending;
        ChunkPos readyPos;
        ChunkAccess readyAccess;
        Map<Long, ProtoChunk> readyHalo;

        boolean copyPending;
        int copyNextY;
        ChunkAccess copySource;
        ChunkPos copyPos;

        Job(
                ServerLevel level,
                ChunkGenerator generator,
                RandomState randomState,
                StructureManager structureManager,
                List<ChunkPos> chunks,
                ServerPlayer requester
        ) {
            this.level = level;
            this.generator = generator;
            this.randomState = randomState;
            this.structureManager = structureManager;
            this.chunks = chunks;
            this.requester = requester;
        }

        void tick() {
            if (idx >= chunks.size()) {
                finishOk();
                return;
            }

            if (postNoisePending) {
                postNoisePending = false;
                if (readyAccess instanceof ProtoChunk proto) {
                    ChunkRegenerator.applyPostNoiseWorldGen(
                            level, readyPos, proto, generator, randomState, structureManager, readyHalo);
                }
                readyHalo = null;
                copyPending = true;
                copyNextY = level.dimensionType().minY();
                copySource = readyAccess;
                copyPos = readyPos;
                readyAccess = null;
                readyPos = null;
            }

            if (copyPending) {
                int minY = level.dimensionType().minY();
                int maxY = minY + level.dimensionType().height();
                int yEnd = Math.min(copyNextY + ChunkRegenerator.LIVE_COPY_BAND_HEIGHT, maxY);
                ChunkRegenerator.applyNoiseToLiveChunkBand(level, copyPos, copySource, copyNextY, yEnd);
                copyNextY = yEnd;
                if (copyNextY >= maxY) {
                    LevelChunk done = level.getChunk(copyPos.x, copyPos.z);
                    done.markUnsaved();
                    ChunkRegenerator.broadcastRegeneratedChunk(level, copyPos);
                    copyPending = false;
                    copySource = null;
                    copyPos = null;
                    idx++;
                    ticksWaiting = 0;
                    if (idx >= chunks.size()) {
                        finishOk();
                    }
                }
                return;
            }

            if (chunkGenFuture == null) {
                ChunkPos pos = chunks.get(idx);
                ChunkRegenerator.clearChunkBeforeRegen(level, pos);
                ProtoChunk fresh = ChunkRegenerator.createEmptyProto(level, pos);
                chunkGenFuture = ChunkRegenerator.startBiomesThenNoise(
                        generator, randomState, structureManager, fresh);
                neighborPrepFuture = null;
                ticksWaiting = 0;
                return;
            }

            if (!chunkGenFuture.isDone()) {
                ticksWaiting++;
                if (ticksWaiting > MAX_TICKS_WAITING) {
                    chunkGenFuture.cancel(false);
                    abort("timed out (chunk " + chunks.get(idx).x + ", " + chunks.get(idx).z + ")");
                }
                return;
            }

            if (neighborPrepFuture == null) {
                ChunkPos pos = chunks.get(idx);
                neighborPrepFuture = ChunkRegenerator.startNeighborPlaceholdersBiomesNoise(
                        level, pos, generator, randomState, structureManager);
                ticksWaiting = 0;
                return;
            }

            if (!neighborPrepFuture.isDone()) {
                ticksWaiting++;
                if (ticksWaiting > MAX_TICKS_WAITING) {
                    chunkGenFuture.cancel(false);
                    neighborPrepFuture.cancel(false);
                    abort("timed out neighbor prep (chunk " + chunks.get(idx).x + ", " + chunks.get(idx).z + ")");
                }
                return;
            }

            readyPos = chunks.get(idx);
            readyAccess = chunkGenFuture.join();
            readyHalo = neighborPrepFuture.join();
            postNoisePending = true;
            chunkGenFuture = null;
            neighborPrepFuture = null;
        }

        void abort(String reason) {
            CarpetFTVAddition.LOGGER.error("Chunk regeneration aborted: {}", reason);
            notifyFailure(Component.literal("[regen] error: " + reason));
            reset();
        }

        void finishOk() {
            long ms = System.currentTimeMillis() - startedMs;
            notify(Component.literal("[regen] finished " + chunks.size() + " chunk(s) in " + ms + " ms"));
            reset();
        }

        void notifyFailure(Component message) {
            notify(message);
        }

        void notify(Component message) {
            if (requester != null && requester.isAlive()) {
                requester.sendSystemMessage(message);
            } else {
                CarpetFTVAddition.LOGGER.info(message.getString());
            }
        }
    }
}
