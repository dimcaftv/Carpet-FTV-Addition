package dimcaftv.carpet_ftv_addition.mixin;

import dimcaftv.carpet_ftv_addition.Settings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BambooStalkBlock.class)
public abstract class BambooStalkBlockMixin {
    @Shadow
    protected abstract int getHeightAboveUpToMax(BlockGetter level, BlockPos pos);

    private boolean carpetFtv$hasRoomAbove(LevelReader level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos.getY() + getHeightAboveUpToMax(level, pos) + 1);
    }

    @Inject(method = "isValidBonemealTarget", at = @At("HEAD"), cancellable = true)
    private void carpetFtv$preventBonemealAtBuildLimit(LevelReader level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (Settings.antiBambooCrash && !carpetFtv$hasRoomAbove(level, pos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "performBonemeal", at = @At("HEAD"), cancellable = true)
    private void carpetFtv$preventGrowAtBuildLimit(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, CallbackInfo ci) {
        if (Settings.antiBambooCrash && !carpetFtv$hasRoomAbove(level, pos)) {
            ci.cancel();
        }
    }
}
