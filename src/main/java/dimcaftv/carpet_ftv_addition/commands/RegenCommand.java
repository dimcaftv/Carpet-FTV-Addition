package dimcaftv.carpet_ftv_addition.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dimcaftv.carpet_ftv_addition.CarpetFTVAddition;
import dimcaftv.carpet_ftv_addition.regen.FullRegenScheduler;
import dimcaftv.carpet_ftv_addition.regen.RegenScheduler;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;

public final class RegenCommand {
    private static final CommandSpec REGEN = new CommandSpec(
            "regen", "Chunk regeneration", "chunk regeneration", "regeneration", RegenScheduler::tryEnqueue);
    private static final CommandSpec REGEN_FULL = new CommandSpec(
            "regenfull", "Full chunk regeneration", "full chunk regeneration", "full regeneration",
            FullRegenScheduler::tryEnqueue);

    private RegenCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        register(dispatcher, REGEN);
        register(dispatcher, REGEN_FULL);
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandSpec spec) {
        dispatcher.register(Commands.literal(spec.literal())
                .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .executes(ctx -> regen(ctx, spec))
                .then(Commands.argument("from", ColumnPosArgument.columnPos())
                        .then(Commands.argument("to", ColumnPosArgument.columnPos())
                                .executes(ctx -> regenRange(ctx, spec)))));
    }

    private static int regen(CommandContext<CommandSourceStack> ctx, CommandSpec spec) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(source.getPosition()));
        return enqueue(source, level, List.of(chunkPos), spec,
                "Chunk " + chunkPos.x + ", " + chunkPos.z + " in " + level.dimension().identifier()
                        + " queued for " + spec.kind() + ".");
    }

    private static int regenRange(CommandContext<CommandSourceStack> ctx, CommandSpec spec) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        ChunkPos from = ColumnPosArgument.getColumnPos(ctx, "from").toChunkPos();
        ChunkPos to = ColumnPosArgument.getColumnPos(ctx, "to").toChunkPos();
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
        return enqueue(source, level, positions, spec,
                "Chunks " + minX + ".." + maxX + ", " + minZ + ".." + maxZ + " (" + positions.size()
                        + ") in " + level.dimension().identifier() + " queued for " + spec.kind() + ".");
    }

    private static int enqueue(CommandSourceStack source, ServerLevel level, List<ChunkPos> positions,
                               CommandSpec spec, String message) {
        try {
            int n = spec.enqueuer().tryEnqueue(level, positions, source.getPlayer());
            if (n < 0) {
                source.sendFailure(Component.literal("A " + spec.conflictName() + " is already running."));
                return 0;
            }
            if (n == 0) {
                source.sendFailure(Component.literal("No chunks to regenerate."));
                return 0;
            }
            source.sendSuccess(() -> Component.literal(message), true);
            return n;
        } catch (Exception e) {
            CarpetFTVAddition.LOGGER.error("{} failed in {}", spec.title(), level.dimension().identifier(), e);
            source.sendFailure(Component.literal(spec.title() + " failed: " + e.getMessage()));
            return 0;
        }
    }

    @FunctionalInterface
    private interface Enqueuer {
        int tryEnqueue(ServerLevel level, List<ChunkPos> chunks, ServerPlayer requester);
    }

    private record CommandSpec(String literal, String title, String conflictName, String kind, Enqueuer enqueuer) {
    }
}
