package rotp.addons.maidinheaven.config;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings (rotp_maid_in_heaven-server.toml); NeoForge sends them to every client that joins. */
public final class MihConfig {
    public static final List<String> DEFAULT_JOB_STANDS = List.of(
            "rotp_whitesnake:whitesnake", "rotp_cm:cmoon", "cmoon_rm:cmoon", "rotp_mih:made_in_heaven");
    /** The core's The World family (core, OVA, Shadow) and Diego's THE WORLD, its own id and family. */
    public static final List<String> DEFAULT_THE_WORLD_STANDS = List.of(
            "jojo_ripples:the_world", "rotp_ova_addon:the_world_ova", "rotp_shadowtheworld:shadowtheworld",
            "rotp_theworld:the_world");

    public enum Audience {
        OWNER,
        NEARBY
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> JOB_STANDS;
    public static final ModConfigSpec.BooleanValue OWNER_GIFT;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> THE_WORLD_STANDS;
    public static final ModConfigSpec.DoubleValue THE_WORLD_AWAKENS_WHITESNAKE;
    public static final ModConfigSpec.BooleanValue ALLOW_DISC_STANDS_FOR_MAID;
    public static final ModConfigSpec.IntValue MAX_STANDS_AT_ONCE;
    public static final ModConfigSpec.DoubleValue STAND_SPACING;
    public static final ModConfigSpec.BooleanValue COMBAT_DISC_THEFT;
    public static final ModConfigSpec.IntValue COMBAT_DISC_THEFT_COOLDOWN_SECONDS;
    public static final ModConfigSpec.BooleanValue MONOLOGUE_ENABLED;
    public static final ModConfigSpec.EnumValue<Audience> MONOLOGUE_AUDIENCE;
    public static final ModConfigSpec.IntValue MONOLOGUE_RADIUS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.translation("rotp_maid_in_heaven.configuration.job").push("job");
        JOB_STANDS = builder
                .comment("Stands that unlock the Maid in Heaven job and the owner's disc gift.")
                .translation("rotp_maid_in_heaven.configuration.jobStands")
                .defineListAllowEmpty("jobStands", DEFAULT_JOB_STANDS, () -> "rotp_whitesnake:whitesnake",
                        value -> value instanceof String text && ResourceLocation.tryParse(text) != null);
        OWNER_GIFT = builder
                .comment("The owner may give his own Stand-less maid a disc of one of these Stands (sneak + use).")
                .translation("rotp_maid_in_heaven.configuration.ownerGift")
                .define("ownerGift", true);
        THE_WORLD_STANDS = builder
                .comment("Stands of an owner whose maid awakens as Whitesnake (Arrow, virus or any random roll).")
                .translation("rotp_maid_in_heaven.configuration.theWorldStands")
                .defineListAllowEmpty("theWorldStands", DEFAULT_THE_WORLD_STANDS, () -> "jojo_ripples:the_world",
                        value -> value instanceof String text && ResourceLocation.tryParse(text) != null);
        THE_WORLD_AWAKENS_WHITESNAKE = builder
                .comment("The chance (0 to 1) that such a maid's random awakening gives Whitesnake.")
                .translation("rotp_maid_in_heaven.configuration.theWorldAwakensWhitesnake")
                .defineInRange("theWorldAwakensWhitesnake", 1.0D, 0.0D, 1.0D);
        builder.pop();
        builder.translation("rotp_maid_in_heaven.configuration.stands").push("stands");
        ALLOW_DISC_STANDS_FOR_MAID = builder
                .comment("The maid may use Stands from the front of her disc backpack.")
                .translation("rotp_maid_in_heaven.configuration.allowDiscStandsForMaid")
                .define("allowDiscStandsForMaid", true);
        MAX_STANDS_AT_ONCE = builder
                .comment("Stands she may have out at once, her own included.")
                .translation("rotp_maid_in_heaven.configuration.maxStandsAtOnce")
                .defineInRange("maxStandsAtOnce", 3, 1, 8);
        STAND_SPACING = builder
                .comment("The gap between two Stands of her formation, in blocks.")
                .translation("rotp_maid_in_heaven.configuration.standSpacing")
                .defineInRange("standSpacing", 0.5D, 0.25D, 2.0D);
        COMBAT_DISC_THEFT = builder
                .comment("With her Stand-fight switch on, her Whitesnake takes the discs of enemy creatures that use"
                        + " Stands.")
                .translation("rotp_maid_in_heaven.configuration.combatDiscTheft")
                .define("combatDiscTheft", true);
        COMBAT_DISC_THEFT_COOLDOWN_SECONDS = builder
                .comment("Seconds between two such attempts (0: Whitesnake's own timer only).")
                .translation("rotp_maid_in_heaven.configuration.combatDiscTheftCooldownSeconds")
                .defineInRange("combatDiscTheftCooldownSeconds", 30, 0, 600);
        builder.pop();
        builder.translation("rotp_maid_in_heaven.configuration.monologue").push("monologue");
        MONOLOGUE_ENABLED = builder
                .comment("The maid's lines in chat each time she extracts her owner's Stand.")
                .translation("rotp_maid_in_heaven.configuration.monologueEnabled")
                .define("monologueEnabled", true);
        MONOLOGUE_AUDIENCE = builder
                .comment("OWNER: only the owner sees them. NEARBY: also players within monologueRadius.")
                .translation("rotp_maid_in_heaven.configuration.monologueAudience")
                .defineEnum("monologueAudience", Audience.OWNER);
        MONOLOGUE_RADIUS = builder
                .comment("Blocks from the maid, for NEARBY.")
                .translation("rotp_maid_in_heaven.configuration.monologueRadius")
                .defineInRange("monologueRadius", 16, 4, 64);
        builder.pop();
        SPEC = builder.build();
    }

    private MihConfig() {}

    /** Whether this Stand id unlocks the job; the defaults before the config has loaded. */
    public static boolean isJobStand(ResourceLocation standId) {
        if (standId == null) {
            return false;
        }
        List<? extends String> stands = SPEC.isLoaded() ? JOB_STANDS.get() : DEFAULT_JOB_STANDS;
        return stands.contains(standId.toString());
    }

    public static boolean isTheWorld(ResourceLocation standId) {
        if (standId == null) {
            return false;
        }
        List<? extends String> stands = SPEC.isLoaded() ? THE_WORLD_STANDS.get() : DEFAULT_THE_WORLD_STANDS;
        return stands.contains(standId.toString());
    }

    public static double theWorldAwakensWhitesnake() {
        return SPEC.isLoaded() ? THE_WORLD_AWAKENS_WHITESNAKE.get() : 1.0D;
    }

    public static boolean ownerGift() {
        return !SPEC.isLoaded() || OWNER_GIFT.get();
    }

    public static boolean allowDiscStandsForMaid() {
        return !SPEC.isLoaded() || ALLOW_DISC_STANDS_FOR_MAID.get();
    }

    public static int maxStandsAtOnce() {
        return SPEC.isLoaded() ? MAX_STANDS_AT_ONCE.get() : 3;
    }

    public static float standSpacing() {
        return SPEC.isLoaded() ? STAND_SPACING.get().floatValue() : 0.5F;
    }

    public static boolean combatDiscTheft() {
        return !SPEC.isLoaded() || COMBAT_DISC_THEFT.get();
    }

    public static int combatDiscTheftCooldownSeconds() {
        return SPEC.isLoaded() ? COMBAT_DISC_THEFT_COOLDOWN_SECONDS.get() : 30;
    }

    public static boolean monologueEnabled() {
        return !SPEC.isLoaded() || MONOLOGUE_ENABLED.get();
    }

    public static Audience monologueAudience() {
        return SPEC.isLoaded() ? MONOLOGUE_AUDIENCE.get() : Audience.OWNER;
    }

    public static int monologueRadius() {
        return SPEC.isLoaded() ? MONOLOGUE_RADIUS.get() : 16;
    }
}
