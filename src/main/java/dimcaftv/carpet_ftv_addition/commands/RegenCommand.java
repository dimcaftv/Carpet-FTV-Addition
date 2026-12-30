package dimcaftv.carpet_ftv_addition.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dimcaftv.carpet_ftv_addition.CarpetFTVAddition;
import dimcaftv.carpet_ftv_addition.regen.RegenScheduler;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;

public final class RegenCommand {
    private RegenCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("regen")
                .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .executes(RegenCommand::regen)
                .then(Commands.argument("from", ColumnPosArgument.columnPos())
                        .then(Commands.argument("to", ColumnPosArgument.columnPos())
                                .executes(RegenCommand::regenRange))));
    }

    private static int regen(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(source.getPosition()));
        return enqueue(source, level, List.of(chunkPos),
                "Chunk " + chunkPos.x + ", " + chunkPos.z + " in " + level.dimension().identifier()
                        + " queued for regeneration.");
    }

    private static int regenRange(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        ColumnPos fromPos = ColumnPosArgument.getColumnPos(ctx, "from");
        ColumnPos toPos = ColumnPosArgument.getColumnPos(ctx, "to");
        ChunkPos from = fromPos.toChunkPos();
        ChunkPos to = toPos.toChunkPos();
        int minX = Math.min(from.x, to.x);
        int maxX = Math.max(from.x, to.x);
        int minZ = Math.min(from.z, to.z);
        int maxZ = Math.max(from.z, to.z);
        List<ChunkPos> positions = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                positions.add(new ChunkPos(x, z));
            }
        }
        return enqueue(source, level, positions,
                "Chunks " + minX + ".." + maxX + ", " + minZ + ".." + maxZ + " (" + positions.size()
                        + ") in " + level.dimension().identifier() + " queued for regeneration.");
    }

    private static int enqueue(CommandSourceStack source, ServerLevel level, List<ChunkPos> positions, String message) {
        try {
            int n = RegenScheduler.tryEnqueue(level, positions, source.getPlayer());
            if (n < 0) {
                source.sendFailure(Component.literal("A chunk regeneration is already running."));
                return 0;
            }
            if (n == 0) {
                source.sendFailure(Component.literal("No chunks to regenerate."));
                return 0;
            }
            source.sendSuccess(() -> Component.literal(message), true);
            return n;
        } catch (Exception e) {
            CarpetFTVAddition.LOGGER.error("Chunk regeneration failed in {}", level.dimension().identifier(), e);
            source.sendFailure(Component.literal("Chunk regeneration failed: " + e.getMessage()));
            return 0;
        }
    }
}
