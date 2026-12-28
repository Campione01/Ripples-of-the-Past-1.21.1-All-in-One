package rotp.addons.novemberrain.rainfx;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.TranslatableEnum;
import rotp.addons.novemberrain.rainfx.detect.WeatherVisibility.Verdict;

/**
 * Who draws a zone's rain on this client. VANILLA: no shader pack, the weather pass draws vanilla rain. STREAKS: the
 * pack shows what its weather pass draws, so the zone's streaks go through it and take its look. OWN: the pack hides its
 * weather pass in clear weather (or that cannot be told), so November Rain draws its own rain over the pack's image.
 * Chosen from what the pack's programs do, never from its name.
 */
public enum RainFxScope {
    VANILLA,
    STREAKS,
    OWN;

    /** The client setting: AUTO by detection, or a scope forced while a pack is in use. */
    public enum Setting implements TranslatableEnum {
        AUTO,
        STREAKS,
        OWN;

        @Override
        public Component getTranslatedName() {
            return Component.translatable("rotp_november_rain.configuration.novemberRainShaderRain."
                    + name().toLowerCase(Locale.ROOT));
        }
    }

    /**
     * The scope: no pack, vanilla whatever else is known; a forced setting next; then the programs' verdict, the probe's
     * when they could not tell, and OWN, which shows under any pack, when neither could. A probe that saw nothing where
     * the programs said VISIBLE wins: the streaks would not show.
     */
    public static RainFxScope decide(boolean packInUse, Setting setting, Verdict staticVerdict,
            @Nullable Verdict probeVerdict) {
        if (!packInUse) return VANILLA;
        if (setting != Setting.AUTO) {
            return setting == Setting.STREAKS ? STREAKS : OWN;
        }
        boolean probeDecides = staticVerdict == Verdict.UNDECIDED
                || staticVerdict == Verdict.VISIBLE && probeVerdict == Verdict.HIDDEN;
        Verdict verdict = probeDecides ? probeVerdict : staticVerdict;
        if (verdict == Verdict.VISIBLE) {
            return STREAKS;
        }
        return OWN;
    }
}
