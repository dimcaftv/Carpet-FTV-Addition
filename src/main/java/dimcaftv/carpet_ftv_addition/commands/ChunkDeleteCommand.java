package dimcaftv.carpet_ftv_addition.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dimcaftv.carpet_ftv_addition.CarpetFTVAddition;
import dimcaftv.carpet_ftv_addition.chunkdelete.ChunkDeletionManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.stream.Collectors;

public final class ChunkDeleteCommand {
    private ChunkDeleteCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("chunkdelete")
                .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .then(Commands.literal("queue")
                        .then(Commands.argument("ticks", LongArgumentType.longArg(0))
                                .executes(ctx -> queue(ctx, -1))
                                .then(Commands.argument("radius", LongArgumentType.longArg(0))
                                        .executes(ctx -> queue(ctx, LongArgumentType.getLong(ctx, "radius"))))
                                .then(Commands.argument("from", ColumnPosArgument.columnPos())
                                        .then(Commands.argument("to", ColumnPosArgument.columnPos())
                                                .executes(ctx -> queueRange(ctx, LongArgumentType.getLong(ctx, "ticks"))))))
                        .then(Commands.argument("from", ColumnPosArgument.columnPos())
                                .then(Commands.argument("to", ColumnPosArgument.columnPos())
                                        .executes(ctx -> queueRange(ctx, null)))))
                .then(Commands.literal("list").executes(ChunkDeleteCommand::list))
                .then(Commands.literal("clear").executes(ChunkDeleteCommand::clear)));
    }

    private static int queue(CommandContext<CommandSourceStack> ctx, long exclusionRadius) {
        CommandSourceStack source = ctx.getSource();
        long ticks = LongArgumentType.getLong(ctx, "ticks");
        ServerLevel level = source.getLevel();
        try {
            ChunkDeletionManager.ScanResult result = ChunkDeletionManager.queueScan(level, ticks, exclusionRadius);
            String dimension = level.dimension().identifier().toString();
            source.sendSuccess(() -> Component.literal(
                    "Chunk scan " + dimension + ": checked " + result.scanned() + " chunks, " + result.matched()
                            + " with inhabitedTime < " + ticks + ", added " + result.added()
                            + ", already queued " + result.alreadyQueued() + ", skipped by tickets "
                            + result.skippedTickets() + ". Restart the server to apply."), true);
            return (int) Math.min(Integer.MAX_VALUE, result.added());
        } catch (Exception e) {
            CarpetFTVAddition.LOGGER.error("Chunk deletion scan failed in {}", level.dimension().identifier(), e);
            source.sendFailure(Component.literal("Chunk scan failed: " + e.getMessage()));
            return 0;
        }
    }

    private static int queueRange(CommandContext<CommandSourceStack> ctx, Long ticks) {
        CommandSourceStack source = ctx.getSource();
        ChunkPos from = ColumnPosArgument.getColumnPos(ctx, "from").toChunkPos();
        ChunkPos to = ColumnPosArgument.getColumnPos(ctx, "to").toChunkPos();
        ServerLevel level = source.getLevel();
        try {
            ChunkDeletionManager.ScanResult result = ticks == null
                    ? ChunkDeletionManager.queueArea(level, from, to)
                    : ChunkDeletionManager.queueArea(level, ticks, from, to);
            String dimension = level.dimension().identifier().toString();
            String filter = ticks == null ? "" : result.matched() + " with inhabitedTime < " + ticks + ", ";
            source.sendSuccess(() -> Component.literal(
                    "Chunk rectangle " + Math.min(from.x, to.x) + ".." + Math.max(from.x, to.x) + ", "
                            + Math.min(from.z, to.z) + ".." + Math.max(from.z, to.z) + " in " + dimension
                            + ": checked " + result.scanned() + " chunks, " + filter + "added " + result.added()
                            + ", already queued " + result.alreadyQueued() + ", skipped by tickets "
                            + result.skippedTickets() + ". Restart the server to apply."), true);
            return (int) Math.min(Integer.MAX_VALUE, result.added());
        } catch (Exception e) {
            CarpetFTVAddition.LOGGER.error("Chunk deletion scan failed in {}", level.dimension().identifier(), e);
            source.sendFailure(Component.literal("Chunk scan failed: " + e.getMessage()));
            return 0;
        }
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        Map<String, LinkedHashSet<Long>> pending;
        try {
            pending = ChunkDeletionManager.getPending(source.getServer());
        } catch (Exception e) {
            source.sendFailure(Component.literal("Failed to read pending chunk deletion list: " + e.getMessage()));
            return 0;
        }
        int total = pending.values().stream().mapToInt(LinkedHashSet::size).sum();
        if (total == 0) {
            source.sendSuccess(() -> Component.literal("No chunks are queued for deletion."), false);
            return 0;
        }
        String summary = pending.entrySet().stream()
                .filter(e -> !e.getValue().isEmpty())
                .map(e -> e.getKey() + "=" + e.getValue().size())
                .collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.literal("Queued chunks for deletion (" + total + "): " + summary
                + ". Applied on next server start."), false);
        return total;
    }

    private static int clear(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        try {
            ChunkDeletionManager.clear(source.getServer());
            source.sendSuccess(() -> Component.literal("Cleared pending chunk deletion list."), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("Failed to clear pending chunk deletions: " + e.getMessage()));
            return 0;
        }
    }
}
