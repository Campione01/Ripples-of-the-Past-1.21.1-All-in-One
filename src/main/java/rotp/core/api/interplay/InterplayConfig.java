package rotp.core.api.interplay;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Server values, synced to clients for ability checks. Switches govern new triggers only. */
public final class InterplayConfig {
    private static final Map<String, ModConfigSpec.BooleanValue> FEATURES = new LinkedHashMap<>();
    private static final ModConfigSpec.IntValue RAPIER_RESOLVE;
    private static final ModConfigSpec.DoubleValue SUN_RADIUS;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_RULES;
    public static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("interplay");
        RAPIER_RESOLVE = builder.defineInRange("rapierContactResolve", 0, 0, 4);
        SUN_RADIUS = builder.defineInRange("sunRadius", 32.0, 0.0, Double.MAX_VALUE);
        DISABLED_RULES = builder.defineListAllowEmpty("disabledRules", List.<String>of(),
                () -> "", entry -> entry instanceof String);
        for (String feature : List.of(
                "rapier_deflect", "rapier_hit", "rapier_block", "rapier_projectile",
                "fire_light", "fire_melt", "fire_prime_tnt", "cold_freeze", "cold_douse",
                "water_douse", "water_hydrate", "water_soak", "water_fill",
                "rhcp_water_field", "sun_light", "sun_weakness", "purple_haze_light", "catch_rain_field",
                "barrage_creeper_daze", "wall_slam", "fire_stand_furnace", "stand_redstone",
                "sheer_heart_heat", "beyond_calamity")) {
            FEATURES.put(feature, builder.define(feature, true));
        }
        builder.pop();
        SPEC = builder.build();
    }

    private InterplayConfig() {}

    public static ModConfigSpec.BooleanValue switchFor(String feature) { return FEATURES.get(feature); }
    public static boolean enabled(net.minecraft.resources.ResourceLocation id) {
        return !DISABLED_RULES.get().contains(id.toString()) && enabled(id.getPath());
    }

    public static boolean enabled(String feature) {
        var setting = FEATURES.get(feature);
        return setting == null ? !DISABLED_RULES.get().contains(feature) : setting.get();
    }
    public static int rapierResolve() { return RAPIER_RESOLVE.get(); }
    public static double sunRadius() { return SUN_RADIUS.get(); }
}
