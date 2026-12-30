package dimcaftv.carpet_ftv_addition.regen;

import dimcaftv.carpet_ftv_addition.CarpetFTVAddition;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.List;

public final class FullRegenScheduler {
    static final int MAX_TICKS_WAITING = 7200;
    private static final Object LOCK = new Object();
    private static Job active;

    private FullRegenScheduler() {
    }

    public static int tryEnqueue(ServerLevel level, List<ChunkPos> chunks, ServerPlayer requester) {
        synchronized (LOCK) {
            if (active != null) {
                return -1;
            }
            if (chunks.isEmpty()) {
                return 0;
            }
            for (ChunkPos pos : chunks) {
                if (level.getChunkSource().getChunkNow(pos.x, pos.z) == null) {
                    throw new IllegalStateException("Chunk " + pos + " is not loaded");
                }
            }
            active = new Job(level, List.copyOf(chunks), requester);
            return chunks.size();
        }
    }

    public static void reset() {
        synchronized (LOCK) {
            active = null;
        }
    }

    public static void tick(MinecraftServer server) {
        FullRegenTickingGuard.tick();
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
            CarpetFTVAddition.LOGGER.error("Full chunk regeneration job failed", t);
            if (job.operation != null) {
                try {
                    job.operation.abort();
                } catch (Throwable ignored) {
                }
            }
            job.notifyFailure(Component.literal("[regenfull] error: " + t.getMessage()));
            reset();
        }
    }

    private static final class Job {
        final ServerLevel level;
        final List<ChunkPos> chunks;
        final ServerPlayer requester;
        final long startedMs = System.currentTimeMillis();
        int idx;
        FullChunkRegenerator.Op operation;

        Job(ServerLevel level, List<ChunkPos> chunks, ServerPlayer requester) {
            this.level = level;
            this.chunks = chunks;
            this.requester = requester;
        }

        void tick() {
            if (idx >= chunks.size()) {
                finishOk();
                return;
            }
            if (operation == null) {
                operation = FullChunkRegenerator.create(level, chunks.get(idx));
            }
            if (operation.tick()) {
                operation = null;
                idx++;
                if (idx >= chunks.size()) {
                    finishOk();
                }
            }
        }

        void finishOk() {
            long ms = System.currentTimeMillis() - startedMs;
            notify(Component.literal("[regenfull] finished " + chunks.size() + " chunk(s) in " + ms + " ms"));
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
