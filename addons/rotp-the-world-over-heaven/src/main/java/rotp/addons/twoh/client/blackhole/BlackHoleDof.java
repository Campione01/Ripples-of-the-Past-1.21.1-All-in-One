package rotp.addons.twoh.client.blackhole;

import java.lang.invoke.MethodHandle;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
import rotp.addons.twoh.compat.TwohIrisHooks;

/**
 * The shader pack's depth of field, which the hole follows only while the pack's own is on (BLACKHOLE-FX.md 6.4): the
 * pack's {@code DOF} switch and its parameters read from Iris's option values, by what the pack declares and never by
 * its name. A pack with {@code DOF_BLUR} is blurred by iterationRP's formula (DOF_BLUR x P11 x |d - f| / (d f), capped at
 * DOF_MAX_COC, eased by DOF_DEPTH_SMMOOTH_HALFLIFE, CAMERA_FOCUS_MODE 1 for a fixed CAMERA_FOCAL_POINT); one with
 * {@code DOF_STRENGTH} by MakeUp's (its noisedBlur, centerDepthHalflife 0.66); any other by iterationRP's defaults.
 * Unreadable or absent: no blur. Read again whenever the pack object changes. The realistic canon FX
 * follow the pack's depth of field through the same reading (client/canonfx/real).
 */
@OnlyIn(Dist.CLIENT)
public final class BlackHoleDof {
    public enum Kind { OFF, ITRP, MAKEUP }

    /** What the composite and the focus pass are given. */
    public record Settings(Kind kind, float a, float b, boolean reference, float halfLife, float fixedFocus) {
        static final Settings OFF = new Settings(Kind.OFF, 0, 0, false, 1.0F, 0.0F);
    }

    @Nullable private static Object readPack;
    private static Settings settings = Settings.OFF;
    @Nullable private static Access bindings;
    private static boolean unavailable;

    private BlackHoleDof() {}

    /** The settings for the pack in use; OFF with no pack or when its depth of field is off. */
    public static Settings current(boolean underPack) {
        if (!underPack) {
            readPack = null;
            settings = Settings.OFF;
            return settings;
        }
        if (unavailable) return Settings.OFF;
        ModList mods = ModList.get();
        if (mods == null || !mods.isLoaded("iris")) return Settings.OFF;

        TwohIrisHooks.Member calling = TwohIrisHooks.CURRENT_PACK;
        try {
            Access access = bindings;
            if (access == null) {
                // The render route has already observed an active shader pack, so Iris is ready here.
                access = Access.bind(BlackHoleDof.class.getClassLoader());
                bindings = access;
            }
            Object pack = access.currentPack();
            if (pack != readPack) {
                calling = TwohIrisHooks.GET_OPTIONS;
                settings = pack == null ? Settings.OFF : read(access, pack);
                readPack = pack;
            }
            return settings;
        } catch (Throwable failure) {
            TwohIrisHooks.warn(TwohIrisHooks.DOF_BRANCH, calling, failure);
            unavailable = true;
            readPack = null;
            settings = Settings.OFF;
            return settings;
        }
    }

    private static Settings read(Access access, Object pack) throws Throwable {
        Object values = access.values(pack);
        Map<?, ?> booleans = access.booleanOptions(values);
        Map<?, ?> strings = access.stringOptions(values);
        boolean on = booleans.containsKey("DOF") && access.bool(values, "DOF");
        Map<String, String> read = new HashMap<>();
        for (String name : NUMBERS) {
            if (strings.containsKey(name)) {
                read.put(name, access.string(values, name));
            }
        }
        return decide(booleans.containsKey("DOF"), on, read);
    }

    private static final String[] NUMBERS = {"DOF_STRENGTH", "DOF_BLUR", "DOF_MAX_COC", "DOF_BLUR_REFERENCE",
            "DOF_DEPTH_SMMOOTH_HALFLIFE", "CAMERA_FOCUS_MODE", "CAMERA_FOCAL_POINT"};

    /**
     * What a pack's options mean for the hole: nothing unless it declares a {@code DOF} switch and the switch is on;
     * MakeUp's formula for a pack with DOF_STRENGTH and no DOF_BLUR; iterationRP's for any other, with its defaults for
     * what the pack does not declare. {@code strings} holds the declared string options' values.
     */
    static Settings decide(boolean declaresDof, boolean dofOn, Map<String, String> strings) {
        if (!declaresDof || !dofOn) {
            return Settings.OFF;
        }
        if (strings.containsKey("DOF_STRENGTH") && !strings.containsKey("DOF_BLUR")) {
            return new Settings(Kind.MAKEUP, number(strings, "DOF_STRENGTH", 0.09F), 0.0F, false, 0.66F, 0.0F);
        }
        float blur = number(strings, "DOF_BLUR", 0.01F);
        float maxCoc = number(strings, "DOF_MAX_COC", 0.02F);
        boolean reference = number(strings, "DOF_BLUR_REFERENCE", 0.0F) > 0.0F;
        float halfLife = number(strings, "DOF_DEPTH_SMMOOTH_HALFLIFE", 1.0F);
        float fixed = number(strings, "CAMERA_FOCUS_MODE", 0.0F) >= 1.0F ? number(strings, "CAMERA_FOCAL_POINT", 10.0F)
                : 0.0F;
        return new Settings(Kind.ITRP, blur, maxCoc, reference, halfLife, fixed);
    }

    private static float number(Map<String, String> strings, String name, float fallback) {
        String v = strings.get(name);
        if (v == null) {
            return fallback;
        }
        try {
            return Float.parseFloat(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** How far the focus moves toward this frame's centre depth in {@code seconds}, for the pack's half-life. */
    public static float blend(Settings s, float seconds) {
        if (s.fixedFocus() > 0.0F) {
            return 1.0F;
        }
        return 1.0F - (float) Math.exp(-seconds * Math.log(2.0) / Math.max(s.halfLife(), 0.01F));
    }

    /** The blur radius in pixels for a hole at {@code d} with the focus at {@code f}, as the composite computes it. */
    static float cocPx(Settings s, float d, float f, float p11, float near, float height) {
        float rel = Math.abs(d - f) / Math.max(d * f, 1.0E-6F);
        return switch (s.kind()) {
            case OFF -> 0.0F;
            case ITRP -> Math.min(s.a() * p11 * (s.reference() ? p11 : 1.0F) * rel, s.b()) * height;
            case MAKEUP -> {
                float x = Math.max(near * rel - 0.000075F, 0.0F) * fovYInverse(p11);
                x = x / (float) Math.sqrt(0.1F + x * x) * s.a();
                yield 0.75F * Math.min(x, 0.1F) * height;
            }
        };
    }

    /** MakeUp's fovYInverse: 1 / atan(1 / P11) * 0.5. */
    public static float fovYInverse(float p11) {
        return 0.5F / (float) Math.atan(1.0 / p11);
    }

    private record Access(MethodHandle getPack, MethodHandle options, MethodHandle values, MethodHandle optionSet,
                          MethodHandle booleans, MethodHandle strings, MethodHandle bool, MethodHandle string) {
        private static Access bind(ClassLoader loader) throws TwohIrisHooks.MissingMember {
            return new Access(TwohIrisHooks.CURRENT_PACK.bind(loader), TwohIrisHooks.GET_OPTIONS.bind(loader),
                    TwohIrisHooks.GET_VALUES.bind(loader), TwohIrisHooks.GET_OPTION_SET.bind(loader),
                    TwohIrisHooks.BOOLEAN_OPTIONS.bind(loader), TwohIrisHooks.STRING_OPTIONS.bind(loader),
                    TwohIrisHooks.BOOLEAN_VALUE.bind(loader), TwohIrisHooks.STRING_VALUE.bind(loader));
        }

        @Nullable
        Object currentPack() throws Throwable {
            return ((Optional<?>) getPack.invoke()).orElse(null);
        }

        Object values(Object pack) throws Throwable {
            return values.invoke(options.invoke(pack));
        }

        Map<?, ?> booleanOptions(Object v) throws Throwable {
            return (Map<?, ?>) booleans.invoke(optionSet.invoke(v));
        }

        Map<?, ?> stringOptions(Object v) throws Throwable {
            return (Map<?, ?>) strings.invoke(optionSet.invoke(v));
        }

        boolean bool(Object v, String name) throws Throwable {
            return (boolean) bool.invoke(v, name);
        }

        String string(Object v, String name) throws Throwable {
            return (String) string.invoke(v, name);
        }
    }
}
