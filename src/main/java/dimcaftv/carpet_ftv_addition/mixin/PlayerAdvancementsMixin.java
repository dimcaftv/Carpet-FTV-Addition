package dimcaftv.carpet_ftv_addition.mixin;

import dimcaftv.carpet_ftv_addition.Settings;
import dimcaftv.carpet_ftv_addition.utils.Utils;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
    @Shadow
    private ServerPlayer player;

    @Inject(
            method = "award",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/advancements/AdvancementRewards;grant(Lnet/minecraft/server/level/ServerPlayer;)V"
            ),
            cancellable = true)
    private void award(AdvancementHolder advancementHolder, String string, CallbackInfoReturnable<Boolean> cir) {
        if (!Settings.fakePlayersAnnounceAdvancements && Utils.isFakePlayer(player)) {
            cir.setReturnValue(true);
        }
    }
}
