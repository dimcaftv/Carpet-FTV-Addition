package dimcaftv.carpet_ftv_addition.utils;

import carpet.patches.EntityPlayerMPFake;
import net.minecraft.world.entity.player.Player;

public class Utils {
    public static boolean isFakePlayer(Player player){
        return player instanceof EntityPlayerMPFake;
    }
}
