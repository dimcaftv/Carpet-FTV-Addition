package dimcaftv.carpet_ftv_addition.mixin;

import dimcaftv.carpet_ftv_addition.Settings;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Inject(method = "sendSystemMessage", at = @At("HEAD"), cancellable = true)
    private void skipAdvancementConsoleLog(Component message, CallbackInfo ci) {
        if (!Settings.consoleLogAdvancements
                && message.getContents() instanceof TranslatableContents contents
                && contents.getKey().startsWith("chat.type.advancement.")) {
            ci.cancel();
        }
    }
}
