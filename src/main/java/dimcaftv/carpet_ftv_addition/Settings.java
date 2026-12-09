package dimcaftv.carpet_ftv_addition;

import carpet.api.settings.Rule;

public class Settings {
    public static final String FTV = "FTV";

    @Rule(categories = { FTV })
    public static boolean fakePlayerAnnounceAdvancements = true;

    @Rule(categories = {FTV})
    public static boolean consoleLogAdvancements = true;
}
