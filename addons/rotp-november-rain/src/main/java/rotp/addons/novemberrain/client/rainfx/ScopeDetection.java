package rotp.addons.novemberrain.client.rainfx;

import java.util.Optional;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.multiplayer.ClientLevel;
import rotp.addons.novemberrain.client.NovemberRainClientConfig;
import rotp.addons.novemberrain.rainfx.RainFxScope;
import rotp.addons.novemberrain.rainfx.detect.WeatherVisibility;
import rotp.addons.novemberrain.rainfx.detect.WeatherVisibility.Verdict;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ShaderPackPrograms;

/**
 * The zone rain's scope for the loaded shader pack and dimension: the programs' static verdict, which the pixel probe
 * confirms when it says VISIBLE, the probe's when they cannot tell, then OWN. Kept per pack object and dimension; the
 * features and the scope are logged once for each, and once more with the probe's cycles and points when it ends.
 * The input is only what core's shaderPackPrograms hands over: no pack name is read.
 */
public final class ScopeDetection {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Object NO_PROGRAMS = new Object();
    /** Dev switch for the live check: run the probe even when the programs decided, and log both. */
    static final boolean FORCE_PROBE = "force".equals(System.getProperty("rotp.nr.rainProbe"));

    private static Object packKey;
    private static String dimension;
    @Nullable
    private static WeatherVisibility.Features features;
    @Nullable
    private static Verdict probeVerdict;
    private static boolean probeDone;
    private static String last = "";

    private ScopeDetection() {}

    /** The scope zones use now; reads the programs only for a new pack object or dimension. Render thread. */
    public static RainFxScope scope(ClientLevel level) {
        boolean pack = ClientRenderCompatibility.snapshot().irisShaderPackInUse();
        RainFxScope.Setting setting = NovemberRainClientConfig.shaderRain();
        // a probe left running would blink the zones that no pack or a forced setting now decides
        if (!pack || setting != RainFxScope.Setting.AUTO) {
            forget();
            return RainFxScope.decide(pack, setting, Verdict.UNDECIDED, null);
        }
        String dim = level.dimension().location().toString();
        Optional<ShaderPackPrograms> programs = ClientRenderCompatibility.shaderPackPrograms(dim);
        Object key = programs.<Object>map(ShaderPackPrograms::packKey).orElse(NO_PROGRAMS);
        if (key != packKey || !dim.equals(dimension)) {
            packKey = key;
            dimension = dim;
            features = programs.map(WeatherVisibility::analyse).orElse(null);
            probeVerdict = null;
            probeDone = false;
            if (!probeWanted()) {
                log(null);
            }
        }
        return RainFxScope.decide(true, setting, staticVerdict(), probeVerdict);
    }

    /**
     * Whether the pixel probe should run for the current pack: its programs could not tell, or they say the weather pass
     * shows (a pack can still blank it in clear weather in a way they miss), or the dev switch is on.
     */
    static boolean probeWanted() {
        return packKey != null && !probeDone && (FORCE_PROBE || staticVerdict() != Verdict.HIDDEN);
    }

    /** The probe's end: its verdict (null when it reached none) and its cycles and points for the log. */
    static void probeFinished(@Nullable Verdict verdict, String detail) {
        probeVerdict = verdict;
        probeDone = true;
        log(detail);
    }

    /** Forgets the pack read at logout, so the next world reads it again. */
    static void forget() {
        packKey = null;
        dimension = null;
        features = null;
        probeVerdict = null;
        probeDone = false;
    }

    /** The last detection line, as logged: for the GameTest log and the live report. */
    public static String lastDetection() {
        return last;
    }

    private static Verdict staticVerdict() {
        return features == null ? Verdict.UNDECIDED : features.verdict();
    }

    private static void log(@Nullable String probeDetail) {
        last = line(probeDetail);
        LOGGER.info("November Rain shader rain: {}", last);
    }

    private static String line(@Nullable String probeDetail) {
        String text = features == null ? "weather=unreadable static=UNDECIDED" : features.logText();
        String probe = probeVerdict != null ? probeVerdict.name() : probeDone ? "none" : "-";
        if (probeDetail != null && !probeDetail.isEmpty()) {
            probe += "(" + probeDetail + ")";
        }
        RainFxScope scope = RainFxScope.decide(true, RainFxScope.Setting.AUTO, staticVerdict(), probeVerdict);
        return "dim=" + dimension + " " + text + " probe=" + probe + " -> " + scope;
    }
}
