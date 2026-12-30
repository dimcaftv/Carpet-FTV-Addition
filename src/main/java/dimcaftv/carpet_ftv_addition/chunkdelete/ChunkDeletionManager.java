package dimcaftv.carpet_ftv_addition.chunkdelete;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dimcaftv.carpet_ftv_addition.CarpetFTVAddition;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.TicketStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class ChunkDeletionManager {
    private static final Gson GSON = new Gson();
    private static final String DIR_NAME = "carpet_ftv_addition";
    private static final String FILE_NAME = "pending_chunk_deletes.json";
    private static final int FORMAT_VERSION = 1;

    private ChunkDeletionManager() {
    }

    private static final class PendingFile {
        int version = FORMAT_VERSION;
        Map<String, List<int[]>> dimensions = new LinkedHashMap<>();
    }

    public record ScanResult(long scanned, long matched, long added, long alreadyQueued, long skippedTickets) {
    }

    private static Path pendingFile(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(DIR_NAME).resolve(FILE_NAME);
    }

    private static Map<String, LinkedHashSet<Long>> load(MinecraftServer server) throws IOException {
        Path file = pendingFile(server);
        Map<String, LinkedHashSet<Long>> result = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) return result;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            PendingFile parsed = GSON.fromJson(reader, PendingFile.class);
            if (parsed == null) return result;
            if (parsed.version != FORMAT_VERSION) {
                throw new IOException("Unsupported pending chunk deletion file version: " + parsed.version);
            }
            if (parsed.dimensions == null) return result;
            for (Map.Entry<String, List<int[]>> entry : parsed.dimensions.entrySet()) {
                LinkedHashSet<Long> positions = result.computeIfAbsent(entry.getKey(), k -> new LinkedHashSet<>());
                if (entry.getValue() == null) continue;
                for (int[] pos : entry.getValue()) {
                    if (pos != null && pos.length == 2) positions.add(ChunkPos.asLong(pos[0], pos[1]));
                }
            }
        } catch (JsonParseException e) {
            throw new IOException("Malformed pending chunk deletion file: " + e.getMessage(), e);
        }
        return result;
    }

    private static void save(MinecraftServer server, Map<String, LinkedHashSet<Long>> pending) throws IOException {
        Path file = pendingFile(server);
        PendingFile out = new PendingFile();
        for (Map.Entry<String, LinkedHashSet<Long>> entry : pending.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            List<int[]> positions = new ArrayList<>(entry.getValue().size());
            for (long pos : entry.getValue()) positions.add(new int[]{ChunkPos.getX(pos), ChunkPos.getZ(pos)});
            out.dimensions.put(entry.getKey(), positions);
        }
        if (out.dimensions.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            GSON.toJson(out, writer);
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static Map<String, LinkedHashSet<Long>> getPending(MinecraftServer server) throws IOException {
        return load(server);
    }

    public static void clear(MinecraftServer server) throws IOException {
        Files.deleteIfExists(pendingFile(server));
    }

    private static boolean hasTickets(TicketStorage tickets, long pos) {
        return !tickets.getTickets(pos).isEmpty();
    }

    private static boolean isExcluded(ChunkPos pos, long radius) {
        if (radius < 0) return false;
        return pos.getMinBlockX() <= radius && pos.getMaxBlockX() >= -radius
                && pos.getMinBlockZ() <= radius && pos.getMaxBlockZ() >= -radius;
    }

    public static ScanResult queueScan(ServerLevel level, long threshold, long exclusionRadius) throws IOException {
        return queueScan(level, threshold, exclusionRadius, null);
    }

    public static ScanResult queueArea(ServerLevel level, long threshold, ChunkPos from, ChunkPos to) throws IOException {
        return queueArea(level, Long.valueOf(threshold), from, to);
    }

    public static ScanResult queueArea(ServerLevel level, ChunkPos from, ChunkPos to) throws IOException {
        return queueArea(level, null, from, to);
    }

    private static ScanResult queueArea(ServerLevel level, Long threshold, ChunkPos from, ChunkPos to) throws IOException {
        int minX = Math.min(from.x, to.x), maxX = Math.max(from.x, to.x);
        int minZ = Math.min(from.z, to.z), maxZ = Math.max(from.z, to.z);
        return queueScan(level, threshold, -1, new Area(minX, maxX, minZ, maxZ));
    }

    private record Area(int minX, int maxX, int minZ, int maxZ) {
        boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        boolean intersectsRegion(int rx, int rz) {
            return rx * 32 <= maxX && rx * 32 + 31 >= minX && rz * 32 <= maxZ && rz * 32 + 31 >= minZ;
        }
    }

    private static ScanResult queueScan(ServerLevel level, Long threshold, long exclusionRadius, Area area) throws IOException {
        MinecraftServer server = level.getServer();
        ResourceKey<Level> dimension = level.dimension();
        String dimensionId = dimension.identifier().toString();

        Map<String, LinkedHashSet<Long>> pending = load(server);
        LinkedHashSet<Long> queued = pending.computeIfAbsent(dimensionId, k -> new LinkedHashSet<>());

        Map<Long, Long> loadedInhabited = new HashMap<>();
        level.getChunkSource().chunkMap.forEachReadyToSendChunk(chunk ->
                loadedInhabited.put(chunk.getPos().toLong(), chunk.getInhabitedTime()));

        // Finish queued chunk writes so region files stay stable while we read them.
        level.getChunkSource().chunkMap.synchronize(true).join();

        TicketStorage tickets = level.getDataStorage().computeIfAbsent(TicketStorage.TYPE);

        long scanned = 0, matched = 0, added = 0, alreadyQueued = 0, skippedTickets = 0;
        for (Map.Entry<Long, Long> entry : loadedInhabited.entrySet()) {
            ChunkPos loadedPos = new ChunkPos(entry.getKey());
            if (isExcluded(loadedPos, exclusionRadius)) continue;
            if (area != null && !area.contains(loadedPos.x, loadedPos.z)) continue;
            scanned++;
            if (threshold != null && entry.getValue() >= threshold) continue;
            matched++;
            if (hasTickets(tickets, entry.getKey())) {
                skippedTickets++;
                continue;
            }
            if (queued.add(entry.getKey())) added++;
            else alreadyQueued++;
        }

        Path regionDir = DimensionType.getStorageFolder(dimension, server.getWorldPath(LevelResource.ROOT)).resolve("region");
        if (!Files.isDirectory(regionDir)) {
            if (added > 0) save(server, pending);
            return new ScanResult(scanned, matched, added, alreadyQueued, skippedTickets);
        }

        RegionStorageInfo info = new RegionStorageInfo(server.getWorldData().getLevelName(), dimension, "chunk");
        try (DirectoryStream<Path> files = Files.newDirectoryStream(regionDir, "r.*.*.mca")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                String[] parts = name.substring(2, name.length() - 4).split("\\.");
                if (parts.length != 2) continue;
                int rx, rz;
                try {
                    rx = Integer.parseInt(parts[0]);
                    rz = Integer.parseInt(parts[1]);
                } catch (NumberFormatException e) {
                    continue;
                }
                if (area != null && !area.intersectsRegion(rx, rz)) continue;
                RegionFile regionFile;
                try {
                    regionFile = new RegionFile(info, file, regionDir, true);
                } catch (IOException e) {
                    CarpetFTVAddition.LOGGER.warn("Failed to open region file {}", file, e);
                    continue;
                }
                try (regionFile) {
                    for (int lx = 0; lx < 32; lx++) {
                        for (int lz = 0; lz < 32; lz++) {
                            ChunkPos pos = new ChunkPos(rx * 32 + lx, rz * 32 + lz);
                            long key = pos.toLong();
                            if (isExcluded(pos, exclusionRadius) || (area != null && !area.contains(pos.x, pos.z))
                                    || loadedInhabited.containsKey(key) || !regionFile.hasChunk(pos))
                                continue;
                            scanned++;
                            if (threshold != null) {
                                long inhabited;
                                try (DataInputStream in = regionFile.getChunkDataInputStream(pos)) {
                                    if (in == null) continue;
                                    inhabited = NbtIo.read(in, NbtAccounter.unlimitedHeap()).getLongOr("InhabitedTime", 0L);
                                } catch (Exception e) {
                                    CarpetFTVAddition.LOGGER.warn("Failed to read inhabited time of chunk {} in {}", pos, file, e);
                                    continue;
                                }
                                if (inhabited >= threshold) continue;
                            }
                            matched++;
                            if (hasTickets(tickets, key)) {
                                skippedTickets++;
                                continue;
                            }
                            if (queued.add(key)) added++;
                            else alreadyQueued++;
                        }
                    }
                } catch (IOException e) {
                    CarpetFTVAddition.LOGGER.warn("Failed to scan region file {}", file, e);
                }
            }
        }

        if (added > 0) save(server, pending);
        return new ScanResult(scanned, matched, added, alreadyQueued, skippedTickets);
    }

    public static void applyPendingOnStartup(MinecraftServer server) {
        Path file = pendingFile(server);
        if (!Files.isRegularFile(file)) return;

        Map<String, LinkedHashSet<Long>> pending;
        try {
            pending = load(server);
        } catch (Exception e) {
            CarpetFTVAddition.LOGGER.error("Failed to read pending chunk deletion list {}; skipping", file, e);
            return;
        }

        long started = System.currentTimeMillis();
        int deleted = 0, skippedTickets = 0, errors = 0;
        boolean changed = false;
        String levelName = server.getWorldData().getLevelName();
        Path worldRoot = server.getWorldPath(LevelResource.ROOT);

        for (Map.Entry<String, LinkedHashSet<Long>> entry : pending.entrySet()) {
            String dimensionId = entry.getKey();
            LinkedHashSet<Long> positions = entry.getValue();
            if (positions.isEmpty()) continue;

            ResourceKey<Level> dimensionKey;
            try {
                dimensionKey = ResourceKey.create(Registries.DIMENSION, Identifier.parse(dimensionId));
            } catch (Exception e) {
                CarpetFTVAddition.LOGGER.error("Invalid dimension id '{}' in pending chunk deletion list", dimensionId, e);
                errors += positions.size();
                continue;
            }
            Path dimensionFolder = DimensionType.getStorageFolder(dimensionKey, worldRoot);

            TicketStorage tickets = null;
            DimensionDataStorage dataStorage = null;
            try {
                dataStorage = new DimensionDataStorage(dimensionFolder.resolve("data"), server.getFixerUpper(), server.registryAccess());
                tickets = dataStorage.computeIfAbsent(TicketStorage.TYPE);
            } catch (Exception e) {
                CarpetFTVAddition.LOGGER.error("Failed to read saved tickets for {}; keeping its queued chunks", dimensionId, e);
            }

            try {
                if (tickets == null) {
                    errors += positions.size();
                    continue;
                }
                Iterator<Long> iterator = positions.iterator();
                while (iterator.hasNext()) {
                    if (hasTickets(tickets, iterator.next())) {
                        iterator.remove();
                        changed = true;
                        skippedTickets++;
                    }
                }

                Map<Long, List<ChunkPos>> byRegion = new LinkedHashMap<>();
                for (long pos : positions) {
                    ChunkPos chunkPos = new ChunkPos(pos);
                    byRegion.computeIfAbsent(ChunkPos.asLong(chunkPos.getRegionX(), chunkPos.getRegionZ()), k -> new ArrayList<>()).add(chunkPos);
                }

                for (Map.Entry<Long, List<ChunkPos>> regionEntry : byRegion.entrySet()) {
                    int rx = ChunkPos.getX(regionEntry.getKey());
                    int rz = ChunkPos.getZ(regionEntry.getKey());
                    List<ChunkPos> chunks = regionEntry.getValue();

                    RegionFile entities = null, poi = null, chunkRegion = null;
                    boolean openError = false;
                    try {
                        entities = openRegion(levelName, dimensionKey, dimensionFolder.resolve("entities"), "entities", rx, rz);
                    } catch (IOException e) {
                        CarpetFTVAddition.LOGGER.error("Failed to open entities region {}.{} for {}", rx, rz, dimensionId, e);
                        openError = true;
                    }
                    try {
                        poi = openRegion(levelName, dimensionKey, dimensionFolder.resolve("poi"), "poi", rx, rz);
                    } catch (IOException e) {
                        CarpetFTVAddition.LOGGER.error("Failed to open poi region {}.{} for {}", rx, rz, dimensionId, e);
                        openError = true;
                    }
                    try {
                        chunkRegion = openRegion(levelName, dimensionKey, dimensionFolder.resolve("region"), "chunk", rx, rz);
                    } catch (IOException e) {
                        CarpetFTVAddition.LOGGER.error("Failed to open chunk region {}.{} for {}", rx, rz, dimensionId, e);
                        openError = true;
                    }

                    boolean emptyEntities = false, emptyPoi = false, emptyRegion = false;
                    try {
                        if (openError) {
                            errors += chunks.size();
                            continue;
                        }
                        for (ChunkPos chunkPos : chunks) {
                            boolean ok = true;
                            if (entities != null) {
                                try {
                                    entities.clear(chunkPos);
                                } catch (IOException e) {
                                    CarpetFTVAddition.LOGGER.error("Failed to clear entities of chunk {} in {}", chunkPos, dimensionId, e);
                                    ok = false;
                                }
                            }
                            if (poi != null) {
                                try {
                                    poi.clear(chunkPos);
                                } catch (IOException e) {
                                    CarpetFTVAddition.LOGGER.error("Failed to clear poi of chunk {} in {}", chunkPos, dimensionId, e);
                                    ok = false;
                                }
                            }
                            if (ok && chunkRegion != null) {
                                try {
                                    chunkRegion.clear(chunkPos);
                                } catch (IOException e) {
                                    CarpetFTVAddition.LOGGER.error("Failed to clear chunk {} in {}", chunkPos, dimensionId, e);
                                    ok = false;
                                }
                            }
                            if (ok) {
                                positions.remove(chunkPos.toLong());
                                changed = true;
                                deleted++;
                            } else {
                                errors++;
                            }
                        }
                        emptyEntities = entities != null && hasNoChunks(entities, rx, rz);
                        emptyPoi = poi != null && hasNoChunks(poi, rx, rz);
                        emptyRegion = chunkRegion != null && hasNoChunks(chunkRegion, rx, rz);
                    } finally {
                        closeQuietly(entities);
                        closeQuietly(poi);
                        closeQuietly(chunkRegion);
                    }
                    if (emptyEntities) deleteRegion(entities);
                    if (emptyPoi) deleteRegion(poi);
                    if (emptyRegion) deleteRegion(chunkRegion);
                }
            } finally {
                if (dataStorage != null) {
                    try {
                        dataStorage.close();
                    } catch (Exception e) {
                        CarpetFTVAddition.LOGGER.warn("Failed to close ticket storage for {}", dimensionId, e);
                    }
                }
            }
        }

        if (changed) {
            try {
                save(server, pending);
            } catch (IOException e) {
                CarpetFTVAddition.LOGGER.error("Failed to update pending chunk deletion list {}", file, e);
            }
        }
        if (deleted > 0 || skippedTickets > 0 || errors > 0) {
            CarpetFTVAddition.LOGGER.info("Chunk deletion on startup: cleaned {} chunk(s), skipped {} with tickets, {} error(s) in {} ms",
                    deleted, skippedTickets, errors, System.currentTimeMillis() - started);
        }
    }

    private static boolean hasNoChunks(RegionFile regionFile, int rx, int rz) {
        for (int lx = 0; lx < 32; lx++) {
            for (int lz = 0; lz < 32; lz++) {
                if (regionFile.hasChunk(new ChunkPos(rx * 32 + lx, rz * 32 + lz))) return false;
            }
        }
        return true;
    }

    private static void deleteRegion(RegionFile regionFile) {
        if (regionFile == null) return;
        Path path = regionFile.getPath();
        try {
            if (Files.deleteIfExists(path)) {
                CarpetFTVAddition.LOGGER.info("Deleted empty region file {}", path);
            }
        } catch (IOException e) {
            CarpetFTVAddition.LOGGER.warn("Failed to delete empty region file {}", path, e);
        }
    }

    private static RegionFile openRegion(String levelName, ResourceKey<Level> dimension, Path folder, String type, int rx, int rz) throws IOException {
        Path file = folder.resolve("r." + rx + "." + rz + ".mca");
        if (!Files.isRegularFile(file)) return null;
        return new RegionFile(new RegionStorageInfo(levelName, dimension, type), file, folder, true);
    }

    private static void closeQuietly(RegionFile regionFile) {
        if (regionFile == null) return;
        try {
            regionFile.close();
        } catch (IOException e) {
            CarpetFTVAddition.LOGGER.warn("Failed to close region file", e);
        }
    }
}
