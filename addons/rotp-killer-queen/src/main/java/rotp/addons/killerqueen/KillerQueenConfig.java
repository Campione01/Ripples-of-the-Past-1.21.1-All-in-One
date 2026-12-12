package rotp.addons.killerqueen;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings (per world, sent to the clients). */
public final class KillerQueenConfig {
    public static final double DEFAULT_BLAST_PIERCING_DAMAGE = 80.0D;
    public static final double DEFAULT_BLAST_MAX_HEALTH_FRACTION = 0.5D;

    public static final int DEFAULT_MARK_LIFETIME_TICKS = 24_000;
    public static final double DEFAULT_BLAST_RANGE = 8.0D;
    public static final int DEFAULT_MAX_TARGETS = 64;
    // owner G7: other creatures set it off for a creature host once their attacks add up to a fifth of its health
    public static final double DEFAULT_CREATURE_TRIGGER_SHARE = 0.2D;
    // owner G11: Killer Queen catches a projectile shot at its host and throws it back, by chance
    public static final double DEFAULT_GUARD_THROW_BACK_CHANCE = 0.5D;
    public static final float BUBBLE_PATH_TNT_POWER = 4.0F;
    public static final double DEFAULT_BUBBLE_PATH_MAX_BLAST_RESISTANCE = BUBBLE_PATH_TNT_POWER * 1.3D / 0.3D - 0.3D;
    public static final double DEFAULT_BUBBLE_REVEAL_PARTICLE_RADIUS = 1.0D;

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue BLAST_PIERCING_DAMAGE;
    public static final ModConfigSpec.DoubleValue BLAST_MAX_HEALTH_FRACTION;
    public static final ModConfigSpec.IntValue MARK_LIFETIME_TICKS;
    public static final ModConfigSpec.DoubleValue BLAST_RANGE;
    public static final ModConfigSpec.IntValue MAX_TARGETS;
    public static final ModConfigSpec.DoubleValue CREATURE_TRIGGER_SHARE;
    public static final ModConfigSpec.DoubleValue GUARD_THROW_BACK_CHANCE;
    public static final ModConfigSpec.BooleanValue BUBBLE_VISIBLE_TO_OTHERS;
    public static final ModConfigSpec.BooleanValue BUBBLE_PATH_BREAKS_BLOCKS;
    public static final ModConfigSpec.DoubleValue BUBBLE_PATH_MAX_BLAST_RESISTANCE;
    public static final ModConfigSpec.DoubleValue BUBBLE_REVEAL_PARTICLE_RADIUS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("The blast of Bites the Dust on the one it condemns.")
                .push("bitesTheDust");
        BLAST_PIERCING_DAMAGE = builder
                .comment("Damage that armour, enchantments, effects, shields, "
                        + "a Stand's guard and every damage cap let through.")
                .defineInRange("blastPiercingDamage",
                        DEFAULT_BLAST_PIERCING_DAMAGE, 0.0D, 100_000.0D);
        BLAST_MAX_HEALTH_FRACTION = builder
                .comment("Explosion damage as a share of the target's own "
                        + "maximum health (0.5 = half); armour, Blast "
                        + "Protection and Resistance reduce it.")
                .defineInRange("blastMaxHealthFraction",
                        DEFAULT_BLAST_MAX_HEALTH_FRACTION, 0.0D, 100.0D);
        MARK_LIFETIME_TICKS = builder
                .comment("How long a time point lasts from its mark, in ticks (20 ticks = 1 second; 24000 = one in-game day).")
                .defineInRange("markLifetimeTicks",
                        DEFAULT_MARK_LIFETIME_TICKS, 1_200, 72_000);
        BLAST_RANGE = builder
                .comment("Blocks around the user that a manual activation blasts. A hosted blast hits only the one "
                        + "who set it off, and attacks on the host count from any distance.")
                .defineInRange("blastRange", DEFAULT_BLAST_RANGE, 1.0D, 32.0D);
        MAX_TARGETS = builder
                .comment("The most creatures and players a manual activation blasts, nearest first.")
                .defineInRange("maxTargets", DEFAULT_MAX_TARGETS, 1, 512);
        CREATURE_TRIGGER_SHARE = builder
                .comment("For a creature host: the damage other creatures' attacks on the host or Killer Queen must "
                        + "add up to, as a share of the host's maximum health (0.2 = a fifth), to set it off; the "
                        + "count restarts after 30 seconds without one. Players set it off with their third attack.")
                .defineInRange("creatureTriggerShare", DEFAULT_CREATURE_TRIGGER_SHARE, 0.01D, 100.0D);
        GUARD_THROW_BACK_CHANCE = builder
                .comment("The chance that Killer Queen catches a projectile shot at its host, or at itself over the "
                        + "host, and throws it back at the one who shot it (0.5 = half). The shot still counts as his "
                        + "attack; one not thrown back is blocked as before.")
                .defineInRange("guardThrowBackChance", DEFAULT_GUARD_THROW_BACK_CHANCE, 0.0D, 1.0D);
        builder.pop();
        builder.comment("Killer Queen's bubble bomb.")
                .translation("rotp_zkq.configuration.bubbleBomb")
                .push("bubbleBomb");
        BUBBLE_VISIBLE_TO_OTHERS = builder
                .comment("Show the bubble to other players who can see Stands throughout its flight.")
                .translation("rotp_zkq.configuration.visibleToOthers")
                .define("visibleToOthers", false);
        BUBBLE_PATH_BREAKS_BLOCKS = builder
                .comment("Allow the bubble to break vulnerable blocks in its path.")
                .translation("rotp_zkq.configuration.pathBreaksBlocks")
                .define("pathBreaksBlocks", true);
        BUBBLE_PATH_MAX_BLAST_RESISTANCE = builder
                .comment("The greatest blast resistance the bubble can break through.")
                .translation("rotp_zkq.configuration.pathMaxBlastResistance")
                .defineInRange("pathMaxBlastResistance", DEFAULT_BUBBLE_PATH_MAX_BLAST_RESISTANCE, 0.0D, Double.MAX_VALUE);
        BUBBLE_REVEAL_PARTICLE_RADIUS = builder
                .comment("A particle this close to the centre of the bubble can reveal it to Stand viewers.")
                .translation("rotp_zkq.configuration.revealParticleRadius")
                .defineInRange("revealParticleRadius", DEFAULT_BUBBLE_REVEAL_PARTICLE_RADIUS, 0.0D, Double.MAX_VALUE);
        builder.pop();
        SPEC = builder.build();
    }

    private KillerQueenConfig() {}

    public static float blastPiercingDamage() {
        return SPEC.isLoaded()
                ? BLAST_PIERCING_DAMAGE.get().floatValue()
                : (float) DEFAULT_BLAST_PIERCING_DAMAGE;
    }

    public static int markLifetimeTicks() {
        return SPEC.isLoaded() ? MARK_LIFETIME_TICKS.get() : DEFAULT_MARK_LIFETIME_TICKS;
    }

    public static double blastRange() {
        return SPEC.isLoaded() ? BLAST_RANGE.get() : DEFAULT_BLAST_RANGE;
    }

    public static int maxTargets() {
        return SPEC.isLoaded() ? MAX_TARGETS.get() : DEFAULT_MAX_TARGETS;
    }

    public static float creatureTriggerShare() {
        return SPEC.isLoaded()
                ? CREATURE_TRIGGER_SHARE.get().floatValue()
                : (float) DEFAULT_CREATURE_TRIGGER_SHARE;
    }

    public static double guardThrowBackChance() {
        return SPEC.isLoaded() ? GUARD_THROW_BACK_CHANCE.get() : DEFAULT_GUARD_THROW_BACK_CHANCE;
    }

    public static float blastMaxHealthFraction() {
        return SPEC.isLoaded()
                ? BLAST_MAX_HEALTH_FRACTION.get().floatValue()
                : (float) DEFAULT_BLAST_MAX_HEALTH_FRACTION;
    }

    public static boolean bubbleVisibleToOthers() {
        return SPEC.isLoaded() && BUBBLE_VISIBLE_TO_OTHERS.get();
    }

    public static boolean bubblePathBreaksBlocks() {
        return !SPEC.isLoaded() || BUBBLE_PATH_BREAKS_BLOCKS.get();
    }

    public static double bubblePathMaxBlastResistance() {
        return SPEC.isLoaded() ? BUBBLE_PATH_MAX_BLAST_RESISTANCE.get() : DEFAULT_BUBBLE_PATH_MAX_BLAST_RESISTANCE;
    }

    public static double bubbleRevealParticleRadius() {
        return SPEC.isLoaded() ? BUBBLE_REVEAL_PARTICLE_RADIUS.get() : DEFAULT_BUBBLE_REVEAL_PARTICLE_RADIUS;
    }
}
