package dimcaftv.carpet_ftv_addition.utils;

import carpet.patches.EntityPlayerMPFake;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;

public class Utils {
    public static boolean isFakePlayer(Player player){
        return player instanceof EntityPlayerMPFake;
    }

    // Vanilla announcements use chat.type.advancement.*; BACAP sends its own tellraw with an English format string.
    public static boolean isAdvancementAnnouncement(Component message) {
        if (!(message.getContents() instanceof TranslatableContents contents)) return false;
        String key = contents.getKey();
        return key.startsWith("chat.type.advancement.");
    }

    // BlazeandCave's Advancements Pack stores the per-player count in this dummy objective.
    public static int getAdvancementCount(ServerPlayer player) {
        Scoreboard scoreboard = player.level().getScoreboard();
        Objective objective = scoreboard.getObjective("bac_advancements");
        if (objective == null) return 0;
        ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(player, objective);
        return score == null ? 0 : score.value();
    }
}
