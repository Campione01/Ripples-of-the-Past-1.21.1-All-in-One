package rotp.addons.madeinheaven;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings shared by the climb, the catch-up and the crossing. */
public final class AgingConfig {
    private static final String PREFIX = "rotp_mih.config.server.aging.";
    public static ModConfigSpec.BooleanValue ENABLED;
    public static ModConfigSpec.IntValue RADIUS;
    public static ModConfigSpec.IntValue POSITIONS;
    public static ModConfigSpec.IntValue CHANGES;
    public static ModConfigSpec.IntValue SLOTS;
    public static ModConfigSpec.IntValue ITEM_CHANGES;
    public static ModConfigSpec.IntValue RESET_ENTITY_BUDGET;
    public static ModConfigSpec.BooleanValue EXEMPT_USER;
    public static ModConfigSpec.BooleanValue FIRE;
    public static ModConfigSpec.BooleanValue CROPS;
    public static ModConfigSpec.BooleanValue GROWTH;
    public static ModConfigSpec.BooleanValue LEAVES;
    public static ModConfigSpec.BooleanValue GRASS;
    public static ModConfigSpec.BooleanValue STONE;
    public static ModConfigSpec.BooleanValue DYE;
    public static ModConfigSpec.BooleanValue SIGNS;
    public static ModConfigSpec.BooleanValue REDSTONE;
    public static ModConfigSpec.BooleanValue WATER;
    public static ModConfigSpec.BooleanValue COPPER;
    public static ModConfigSpec.BooleanValue DRIPSTONE;
    public static ModConfigSpec.BooleanValue CONTAINERS;
    public static ModConfigSpec.BooleanValue FOOD;
    public static ModConfigSpec.BooleanValue DISCS;
    public static ModConfigSpec.BooleanValue DURABILITY;
    public static ModConfigSpec.BooleanValue JAM;
    public static ModConfigSpec.BooleanValue ORBIT;
    public static ModConfigSpec.BooleanValue VARIANTS;

    private AgingConfig() {}

    static void define(ModConfigSpec.Builder builder) {
        builder.translation("rotp_mih.config.server.aging").push("aging");
        ENABLED = builder.translation(PREFIX + "enabled")
                .define("enabled", true);
        RADIUS = builder.translation(PREFIX + "radius")
                .defineInRange("radius", 32, 1, 128);
        POSITIONS = builder.translation(PREFIX + "positions")
                .defineInRange("positions", 1024, 1, 65536);
        CHANGES = builder.translation(PREFIX + "changes")
                .defineInRange("changes", 64, 1, 4096);
        SLOTS = builder.translation(PREFIX + "slots")
                .defineInRange("slots", 192, 1, 8192);
        ITEM_CHANGES = builder.translation(PREFIX + "itemChanges")
                .defineInRange("itemChanges", 48, 1, 4096);
        RESET_ENTITY_BUDGET = builder.translation(PREFIX + "resetEntityBudget")
                .defineInRange("resetEntityBudget", 256, 1, 4096);
        EXEMPT_USER = builder.translation(PREFIX + "exemptUser")
                .define("exemptUser", true);
        FIRE = builder.translation(PREFIX + "fire")
                .define("fire", true);
        CROPS = builder.translation(PREFIX + "crops")
                .define("crops", true);
        GROWTH = builder.translation(PREFIX + "growth")
                .define("growth", true);
        LEAVES = builder.translation(PREFIX + "leaves")
                .define("leaves", true);
        GRASS = builder.translation(PREFIX + "grass")
                .define("grass", true);
        STONE = builder.translation(PREFIX + "stone")
                .define("stone", true);
        DYE = builder.translation(PREFIX + "dye")
                .define("dye", true);
        SIGNS = builder.translation(PREFIX + "signs")
                .define("signs", true);
        REDSTONE = builder.translation(PREFIX + "redstone")
                .define("redstone", true);
        WATER = builder.translation(PREFIX + "water")
                .define("water", true);
        COPPER = builder.translation(PREFIX + "copper")
                .define("copper", true);
        DRIPSTONE = builder.translation(PREFIX + "dripstone")
                .define("dripstone", true);
        CONTAINERS = builder.translation(PREFIX + "containers")
                .define("containers", false);
        FOOD = builder.translation(PREFIX + "food")
                .define("food", true);
        DISCS = builder.translation(PREFIX + "discs")
                .define("discs", true);
        DURABILITY = builder.translation(PREFIX + "durability")
                .define("durability", true);
        JAM = builder.translation(PREFIX + "jam")
                .define("jam", true);
        ORBIT = builder.translation(PREFIX + "orbit")
                .define("orbit", true);
        VARIANTS = builder.translation(PREFIX + "variants")
                .define("variants", true);
        builder.pop();
    }

    public static int radius() {
        return RADIUS.get();
    }

    public static int resetEntityBudget() {
        return RESET_ENTITY_BUDGET.get();
    }

    public static boolean orbit() {
        return ORBIT.get();
    }

    public static boolean variants() {
        return VARIANTS.get();
    }

    public static boolean exemptUser() {
        return EXEMPT_USER.get();
    }
}
