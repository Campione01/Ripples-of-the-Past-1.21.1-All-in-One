package rotp.addons.scarymonsters;

import net.neoforged.neoforge.common.ModConfigSpec;

/** The player's own presentation choices (CLIENT config: never synced, never read by the server). */
public final class ScaryMonstersClientConfig {
    public static final ModConfigSpec.BooleanValue DINOSAURIZED_TEETH;
    public static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        DINOSAURIZED_TEETH = builder.comment("Draw dinosaur teeth along the edges of dinosaurized items. The cyan glint stays either way.")
                .define("dinosaurizedTeeth", true);
        SPEC = builder.build();
    }

    private ScaryMonstersClientConfig() {}

    public static boolean teeth() {
        return !SPEC.isLoaded() || DINOSAURIZED_TEETH.get();
    }
}
