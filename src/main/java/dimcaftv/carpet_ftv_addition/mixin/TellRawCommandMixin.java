package dimcaftv.carpet_ftv_addition.mixin;

import com.mojang.brigadier.context.CommandContext;
import dimcaftv.carpet_ftv_addition.Settings;
import dimcaftv.carpet_ftv_addition.utils.Utils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ComponentArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.TellRawCommand;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TellRawCommand.class)
public abstract class TellRawCommandMixin {
    // shortcut: BACAP broadcasts its advancement messages via tellraw, matched by the English format key.
    @Inject(method = "method_13777", at = @At("HEAD"), cancellable = true)
    private static void suppressAnnouncement(CommandContext<CommandSourceStack> context, CallbackInfoReturnable<Integer> cir) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) return;

        Component message = ComponentArgument.getRawComponent(context, "message");
        if (!Utils.isAdvancementAnnouncement(message)) return;

        if (!Settings.fakePlayerAnnounceAdvancements && Utils.isFakePlayer(player)) {
            cir.setReturnValue(0);
            return;
        }

        // BACAP sends its message before score_add runs, so this advancement is not in the score yet.
        if (Settings.advancementAnnouncementThreshold > 0
                && Utils.getAdvancementCount(player) + 1 < Settings.advancementAnnouncementThreshold) {
            cir.setReturnValue(0);
        }
    }
}
