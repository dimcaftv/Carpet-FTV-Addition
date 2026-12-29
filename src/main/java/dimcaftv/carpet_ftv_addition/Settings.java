package dimcaftv.carpet_ftv_addition;

import carpet.api.settings.Rule;
import carpet.api.settings.Validators;

public class Settings {
    public static final String FTV = "FTV";

    @Rule(categories = { FTV })
    public static boolean fakePlayerAnnounceAdvancements = true;

    @Rule(categories = {FTV})
    public static boolean consoleLogAdvancements = true;

    @Rule(categories = {FTV}, validators = Validators.NonNegativeNumber.class)
    public static int advancementAnnouncementThreshold = 0;

    @Rule(categories = {FTV})
    public static boolean antiBambooCrash = false;
}
