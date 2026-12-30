package dimcaftv.carpet_ftv_addition;

import carpet.CarpetExtension;
import carpet.CarpetServer;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import com.mojang.brigadier.CommandDispatcher;
import dimcaftv.carpet_ftv_addition.chunkdelete.ChunkDeletionManager;
import dimcaftv.carpet_ftv_addition.commands.ChunkDeleteCommand;
import dimcaftv.carpet_ftv_addition.commands.RegenCommand;
import dimcaftv.carpet_ftv_addition.regen.FullRegenScheduler;
import dimcaftv.carpet_ftv_addition.regen.FullRegenTickingGuard;
import dimcaftv.carpet_ftv_addition.regen.RegenScheduler;
import net.fabricmc.api.ModInitializer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

public class CarpetFTVAddition implements CarpetExtension, ModInitializer {
    public static final String MOD_ID = "carpet_ftv_addition";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        CarpetServer.manageExtension(new CarpetFTVAddition());
    }

    @Override
    public void onGameStarted() {
        CarpetServer.settingsManager.parseSettingsClass(Settings.class);
    }

    @Override
    public void onServerLoaded(MinecraftServer server) {
        ChunkDeletionManager.applyPendingOnStartup(server);
    }

    @Override
    public void onTick(MinecraftServer server) {
        RegenScheduler.tick(server);
        FullRegenScheduler.tick(server);
    }

    @Override
    public void onServerClosed(MinecraftServer server) {
        RegenScheduler.reset();
        FullRegenScheduler.reset();
        FullRegenTickingGuard.reset();
    }

    @Override
    public void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext commandBuildContext) {
        ChunkDeleteCommand.register(dispatcher);
        RegenCommand.register(dispatcher);
    }

    @Override
    public Map<String, String> canHasTranslations(String lang) {
        InputStream langFile = CarpetFTVAddition.class.getClassLoader().getResourceAsStream("assets/carpet_ftv_addition/lang/%s.json".formatted(lang));
        if (langFile == null) {
            return Collections.emptyMap();
        }
        String jsonData;
        try {
            jsonData = IOUtils.toString(langFile, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return Collections.emptyMap();
        }
        Gson gson = new GsonBuilder().setStrictness(Strictness.LENIENT).create();
        return gson.fromJson(jsonData, new TypeToken<Map<String, String>>() {}.getType());
    }
}
