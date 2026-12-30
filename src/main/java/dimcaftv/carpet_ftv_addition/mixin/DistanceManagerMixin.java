package dimcaftv.carpet_ftv_addition.mixin;

import dimcaftv.carpet_ftv_addition.regen.FullRegenTickingGuard;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DistanceManager.class)
public abstract class DistanceManagerMixin {
    @Inject(method = "inBlockTickingRange", at = @At("HEAD"), cancellable = true)
    private void carpetFtvAddition$suppressBlockTicking(long pos, CallbackInfoReturnable<Boolean> cir) {
        if (FullRegenTickingGuard.isSuppressed((DistanceManager) (Object) this, pos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "inEntityTickingRange", at = @At("HEAD"), cancellable = true)
    private void carpetFtvAddition$suppressEntityTicking(long pos, CallbackInfoReturnable<Boolean> cir) {
        if (FullRegenTickingGuard.isSuppressed((DistanceManager) (Object) this, pos)) {
            cir.setReturnValue(false);
        }
    }
}
