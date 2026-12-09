package dimcaftv.carpet_ftv_addition.mixin;

import dimcaftv.carpet_ftv_addition.Settings;
import dimcaftv.carpet_ftv_addition.utils.Utils;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
    @Shadow
    private ServerPlayer player;

    @Inject(method = "method_53637", at = @At("HEAD"), cancellable = true)
    private void suppressFakePlayerAnnouncement(AdvancementHolder advancementHolder, DisplayInfo displayInfo, CallbackInfo ci) {
        if (!Settings.fakePlayerAnnounceAdvancements && Utils.isFakePlayer(player)) {
            ci.cancel();
        }
    }
}
