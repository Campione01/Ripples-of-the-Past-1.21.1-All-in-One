package rotp.addons.scarymonsters;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.addons.scarymonsters.skill.CostClass;

public final class ScaryMonstersConfig {
    public static final ModConfigSpec.DoubleValue TOOL_STAMINA, TOOL_DURABILITY_BONUS, TOOL_EFFICIENCY_BONUS,
            TOOL_DAMAGE_BONUS, TOOL_DEFENSE_BONUS, TOOL_REPAIR_PER_HEALTH;
    public static final ModConfigSpec.IntValue TOOL_CHANNEL_TICKS, TOOL_CAP, TOOL_REPAIR_MIN, TOOL_REPAIR_MAX;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> TOOL_CAP_RISES;
    public static final ModConfigSpec.BooleanValue TOOL_GRINDSTONE_REVERTS;
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue
            DRAGON_FORM_DAMAGE_REDUCTION;
    public static final ModConfigSpec.BooleanValue DRAGON_INTIMIDATES_MOBS, OTHERS_MAY_RIDE;
    public static final ModConfigSpec.DoubleValue RIDING_SPEED_SCALE, MAX_SELF_DESTRUCT_POWER;
    public static final ModConfigSpec.BooleanValue SELF_DESTRUCT_BREAKS_BLOCKS, ATTACK_BORN_ENABLED;
    public static final ModConfigSpec.IntValue ATTACK_BORN_CAP, ATTACK_BORN_LIFE_TICKS, ATTACK_BORN_STRIKES;
    public static final ModConfigSpec.DoubleValue ATTACK_BORN_DAMAGE_SCALE;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> BOSS_ENTITIES, NEVER_DINOSAURIFY,
            VIRUS_LARGE_ALLOW;
    public static final ModConfigSpec.IntValue ARMED_WINDOW_TICKS, RESOLVE_WINDOW_TICKS,
            PLAYER_VIRUS_TICKS, CORPSE_PART_VIRUS_TICKS, INFECTION_COOLDOWN_TICKS, MIN_CURE_TICKS, MAX_CURE_TICKS;
    public static final ModConfigSpec.DoubleValue MOB_VIRUS_HEALTH_FLOOR, VIRUS_STAT_FACTOR,
            SMALL_SOURCE_MAX_HEALTH, MEDIUM_SOURCE_MAX_HEALTH,
            SOURCE_REFERENCE_WIDTH, SOURCE_REFERENCE_HEIGHT, SOURCE_REFERENCE_SCALE, SIZE_VARIATION;
    public static final DinosaurSettings SMALL_DINOSAUR, MEDIUM_DINOSAUR, LARGE_DINOSAUR;
    public static final ModConfigSpec.BooleanValue REVERT_ON_OWNER_DEATH, DINOSAUR_CURE, VIRUS_MODDED_LARGE, BITE_INFECTION;
    public static final ModConfigSpec.DoubleValue BITE_SMALL, BITE_MEDIUM, BITE_LARGE, BITE_UNCOMMON, BITE_RARE, BITE_CAP;
    public static final ModConfigSpec.IntValue POSSESSED_PLAYER_MAX_TICKS;
    public static final ModConfigSpec.IntValue ORDER_SECONDS, DISGUISE_SECONDS, POSE_SECONDS, MAX_DINOSAURS_PER_ORDER;
    public static final ModConfigSpec.DoubleValue POSE_COOLDOWN_SECONDS, POSE_STAMINA,
            AMBUSH_MULTIPLIER, AMBUSH_SLEEPER_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue ORDER_COOLDOWN_SECONDS, ORDER_STAMINA, DISGUISE_COOLDOWN_SECONDS,
            DISGUISE_STAMINA;
    public static final ModConfigSpec.DoubleValue CHANNEL_REACH, CHANNEL_STILL_BLOCKS;
    public static final ModConfigSpec.IntValue CHANNEL_BREAK_COOLDOWN_TICKS;
    public static final ChannelSettings SMALL_CHANNEL, MEDIUM_CHANNEL, LARGE_CHANNEL;
    public static final ModConfigSpec.DoubleValue UNCOMMON_COST_FACTOR;
    public static final Map<CostClass, CostSettings> COSTS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("dragon_form");
        DRAGON_FORM_DAMAGE_REDUCTION = builder
                .comment(
                        "Damage reduction ratio in Dragon Form. "
                                + "0.0 gives no reduction and 1.0 gives immunity.")
                .defineInRange(
                        "dragonFormDamageReduction",
                        0.5D,
                        0.0D,
                        1.0D);
        DRAGON_INTIMIDATES_MOBS = builder
                .comment("Whether the roar on entering Dragon Form also freezes nearby creatures, not only players."
                        + " Bosses are never frozen.")
                .define("dragonIntimidatesMobs", true);
        builder.pop();
        builder.push("dinosaurify");
        ARMED_WINDOW_TICKS = builder.defineInRange("armedWindowTicks", 100, 1, Integer.MAX_VALUE);
        RESOLVE_WINDOW_TICKS = builder.defineInRange("resolveWindowTicks", 40, 0, Integer.MAX_VALUE);
        var smallVirusTicks = builder.defineInRange("smallVirusTicks", 80, 1, Integer.MAX_VALUE);
        var mediumVirusTicks = builder.defineInRange("mobVirusTicks", 160, 1, Integer.MAX_VALUE);
        var largeVirusTicks = builder.defineInRange("largeVirusTicks", 300, 1, Integer.MAX_VALUE);
        MOB_VIRUS_HEALTH_FLOOR = builder.defineInRange("mobVirusHealthFloor", 0.25D, 0.0D, 1.0D);
        PLAYER_VIRUS_TICKS = builder.defineInRange("playerVirusTicks", 1200, 1, Integer.MAX_VALUE);
        CORPSE_PART_VIRUS_TICKS = builder.defineInRange("corpsePartVirusTicks", 2400, 0, Integer.MAX_VALUE);
        MIN_CURE_TICKS = builder.defineInRange("minCureTicks", 3600, 1, Integer.MAX_VALUE);
        MAX_CURE_TICKS = builder.defineInRange("maxCureTicks", 6000, 1, Integer.MAX_VALUE);
        REVERT_ON_OWNER_DEATH = builder.define("revertOnOwnerDeath", true);
        DINOSAUR_CURE = builder
                .comment("Whether anyone may cure a dinosaur as a zombie villager is cured (Weakness, then a golden"
                        + " apple). Off: a dinosaur ends only when Scary Monsters dies or its user reverts it.")
                .define("dinosaurCure", false);
        POSSESSED_PLAYER_MAX_TICKS = builder
                .comment("How long a converted player stays a dinosaur at most, in ticks. 0: until Scary Monsters"
                        + " dies or its user reverts the dinosaur.")
                .defineInRange("possessedPlayerMaxTicks", 0, 0, Integer.MAX_VALUE);
        INFECTION_COOLDOWN_TICKS = builder.defineInRange("cooldownTicks", 300, 0, Integer.MAX_VALUE);
        VIRUS_MODDED_LARGE = builder
                .comment("Whether the virus also reaches other mods' large creatures (max health above"
                        + " mediumSourceMaxHealth). Off (the owner's default): only Make Dinosaur's channel reaches them.")
                .define("virusModdedLarge", false);
        VIRUS_LARGE_ALLOW = builder
                .comment("Other mods' large creatures the virus reaches anyway, as entity ids (modid:name) or entity"
                        + " tags (#modid:tag).")
                .defineListAllowEmpty("virusLargeAllow", List.of(), () -> "", ScaryBosses::isEntry);
        VIRUS_STAT_FACTOR = builder
                .comment("Health and attack of a dinosaur the virus made, as a share of one Make Dinosaur made (0.75,"
                        + " the owner's default). A converted player's dinosaur is never weakened. Existing dinosaurs"
                        + " take a change when they load.")
                .defineInRange("virusStatFactor", 0.75D, 0.05D, 1.0D);
        // owner 2026-11-25 (design 0.6.6): a dinosaur's landed hit may pass the virus on
        BITE_INFECTION = builder
                .comment("Whether a landed hit of an owner's dinosaur may put the virus on its target.")
                .define("biteInfection", true);
        BITE_SMALL = builder.comment("A small dinosaur's bite infection chance, in percent.")
                .defineInRange("biteSmall", 6.25D, 0.0D, 100.0D);
        BITE_MEDIUM = builder.comment("A medium dinosaur's bite infection chance, in percent.")
                .defineInRange("biteMedium", 12.5D, 0.0D, 100.0D);
        BITE_LARGE = builder.comment("A large dinosaur's bite infection chance, in percent.")
                .defineInRange("biteLarge", 18.75D, 0.0D, 100.0D);
        BITE_UNCOMMON = builder.comment("What an uncommon kind adds to its bite infection chance, in percent.")
                .defineInRange("biteUncommon", 6.25D, 0.0D, 100.0D);
        BITE_RARE = builder.comment("What a rare kind adds to its bite infection chance, in percent.")
                .defineInRange("biteRare", 12.5D, 0.0D, 100.0D);
        BITE_CAP = builder.comment("The highest bite infection chance, in percent.")
                .defineInRange("biteCap", 25.0D, 0.0D, 100.0D);
        builder.pop();
        builder.push("dinosaur_types");
        SMALL_SOURCE_MAX_HEALTH = builder.defineInRange("smallSourceMaxHealth", 8.0D, 1.0D, 1024.0D);
        MEDIUM_SOURCE_MAX_HEALTH = builder.defineInRange("mediumSourceMaxHealth", 40.0D, 1.0D, 1024.0D);
        SOURCE_REFERENCE_WIDTH = builder.defineInRange("sourceReferenceWidth", 1.2D, 0.01D, 1024.0D);
        SOURCE_REFERENCE_HEIGHT = builder.defineInRange("sourceReferenceHeight", 1.8D, 0.01D, 1024.0D);
        SOURCE_REFERENCE_SCALE = builder.defineInRange("sourceReferenceScale", 0.6D, 0.01D, 1024.0D);
        SIZE_VARIATION = builder.defineInRange("sizeVariation", 0.15D, 0.0D, 0.99D);
        SMALL_DINOSAUR = defineDinosaur(builder, "small", smallVirusTicks, 12.0D, 3.0D, 0.42D, 0.3D, 0.6D);
        MEDIUM_DINOSAUR = defineDinosaur(builder, "medium", mediumVirusTicks, 40.0D, 8.0D, 0.35D, 0.6D, 1.2D);
        LARGE_DINOSAUR = defineDinosaur(builder, "large", largeVirusTicks, 120.0D, 16.0D, 0.28D, 0.8D, 2.0D);
        builder.pop();
        builder.push("bosses");
        BOSS_ENTITIES = builder
                .comment("More bosses that Scary Monsters never affects, as entity ids (modid:name) or entity tags"
                        + " (#modid:tag). The c:bosses tag, the Ender Dragon, the Wither, the Warden and the Elder"
                        + " Guardian always count.")
                .defineListAllowEmpty("bossEntities", List.of(), () -> "", ScaryBosses::isEntry);
        builder.pop();
        builder.push("objects");
        NEVER_DINOSAURIFY = builder
                .comment("Blocks, entities or items that Make Dinosaur always refuses besides rare ones, as ids"
                        + " (modid:name) or tags (#modid:tag).")
                .defineListAllowEmpty("neverDinosaurify", List.of(), () -> "", ScaryBosses::isEntry);
        builder.pop();
        builder.push("orders");
        ORDER_SECONDS = builder
                .comment("How long a Follow, Stay, Go To, Attack, Guard or Stance order lasts at most, in seconds."
                        + " 0 (the owner's default): no limit; an order lasts until it is replaced, cancelled or its"
                        + " target is gone.")
                .defineInRange("orderSeconds", 0, 0, 86400);
        ORDER_COOLDOWN_SECONDS = builder.defineInRange("orderCooldownSeconds", 1.0D, 0.0D, 3600.0D);
        ORDER_STAMINA = builder.defineInRange("orderStamina", 0.0D, 0.0D, 1000.0D);
        DISGUISE_SECONDS = builder
                .comment("How long a small dinosaur stays hidden in a block or object at most, in seconds. 0 (the"
                        + " owner's default): no limit; it waits until it is sprung or revealed.")
                .defineInRange("disguiseSeconds", 0, 0, 86400);
        DISGUISE_COOLDOWN_SECONDS = builder.defineInRange("disguiseCooldownSeconds", 5.0D, 0.0D, 3600.0D);
        DISGUISE_STAMINA = builder.defineInRange("disguiseStamina", 5.0D, 0.0D, 1000.0D);
        POSE_SECONDS = builder.comment("Longest source pose in seconds. Zero keeps it until the order ends.")
                .defineInRange("poseSeconds", 0, 0, 86400);
        POSE_COOLDOWN_SECONDS = builder.comment("Time between source pose orders in seconds.")
                .defineInRange("poseCooldownSeconds", 5.0D, 0.0D, 3600.0D);
        POSE_STAMINA = builder.comment("Stand stamina a source pose order costs per dinosaur.")
                .defineInRange("poseStamina", 5.0D, 0.0D, 1000.0D);
        MAX_DINOSAURS_PER_ORDER = builder.defineInRange("maxDinosaursPerOrder", 8, 1, 64);
        builder.pop();
        builder.push("riding");
        OTHERS_MAY_RIDE = builder.comment("Allow players besides the owner to ride a dinosaur.")
                .define("othersMayRide", false);
        RIDING_SPEED_SCALE = builder.comment("Multiplier for the movement speed of ridden dinosaurs.")
                .defineInRange("speedScale", 1.0D, 0.1D, 4.0D);
        builder.pop();
        builder.push("dinosaurizeTool");
        TOOL_STAMINA = builder.comment("Stamina paid after a successful tool dinosaurization.")
                .translation("scary_monsters.configuration.dinosaurizeTool.stamina")
                .defineInRange("stamina", 40.0D, 0.0D, 1000.0D);
        TOOL_CHANNEL_TICKS = builder.comment("Number of ticks a tool must stay in the selected hand.")
                .defineInRange("channelTicks", 20, 0, 1200);
        TOOL_CAP = builder.comment("Active tool dinosaurizations per owner at Resolve 0.")
                .translation("scary_monsters.configuration.dinosaurizeTool.cap")
                .defineInRange("cap", 2, 0, 1000);
        TOOL_CAP_RISES = builder.comment("Resolve levels that each grant an additional tool slot.")
                .translation("scary_monsters.configuration.dinosaurizeTool.capRises")
                .defineListAllowEmpty("capRises", List.of(1, 2, 3, 4), () -> 1,
                        value -> value instanceof Integer level && level >= 1 && level <= 4);
        TOOL_DURABILITY_BONUS = builder.comment("Extra durability as a fraction of the original maximum.")
                .defineInRange("durabilityBonus", 0.25D, 0.0D, 1.0D);
        TOOL_EFFICIENCY_BONUS = builder.comment("Extra block-break speed of a main-hand dinosaurized tool.")
                .defineInRange("efficiencyBonus", 0.25D, 0.0D, 1.0D);
        TOOL_DAMAGE_BONUS = builder.comment("Extra melee and projectile damage of a dinosaurized weapon.")
                .defineInRange("damageBonus", 0.25D, 0.0D, 1.0D);
        TOOL_DEFENSE_BONUS = builder.comment("Extra armor and armor toughness of dinosaurized armor.")
                .defineInRange("defenseBonus", 0.25D, 0.0D, 1.0D);
        TOOL_REPAIR_PER_HEALTH = builder.comment("Durability restored per point of the slain mob's maximum health.")
                .defineInRange("repairPerHealth", 0.5D, 0.0D, 100.0D);
        TOOL_REPAIR_MIN = builder.comment("Minimum durability restored per held tool on a qualifying kill.")
                .defineInRange("repairMin", 1, 0, 10000);
        TOOL_REPAIR_MAX = builder.comment("Maximum durability restored per held tool on a qualifying kill.")
                .defineInRange("repairMax", 40, 0, 10000);
        TOOL_GRINDSTONE_REVERTS = builder.comment("A single dinosaurized tool may be restored in a grindstone.")
                .define("grindstoneReverts", true);
        builder.pop();
        builder.push("attackBorn");
        ATTACK_BORN_ENABLED = builder.comment("Allow the armed virus to convert ranged attacks during a dynamic vision counter.")
                .define("enabled", true);
        ATTACK_BORN_CAP = builder.comment("Maximum live attack-born dinosaurs per owner.")
                .defineInRange("liveCap", 8, 0, 64);
        ATTACK_BORN_DAMAGE_SCALE = builder.comment("Multiplier for the original damage an attack-born dinosaur returns.")
                .defineInRange("biteDamageScale", 1.0D, 0.0D, 10.0D);
        ATTACK_BORN_LIFE_TICKS = builder.comment("Lifetime in game ticks before an attack-born dinosaur starts to crumble.")
                .defineInRange("lifeTicks", 400, 1, 12000);
        ATTACK_BORN_STRIKES = builder.comment("Landed strikes before crumbling. Dart raptors always get one strike.")
                .defineInRange("strikes", 2, 1, 20);
        builder.pop();
        builder.push("selfDestruct");
        MAX_SELF_DESTRUCT_POWER = builder.comment("Maximum explosion power when an explosive-source dinosaur self-destructs.")
                .defineInRange("maxPower", 6.0D, 0.1D, 64.0D);
        SELF_DESTRUCT_BREAKS_BLOCKS = builder.comment("Allow self-destruct explosions to break blocks when mobGriefing is enabled.")
                .define("breaksBlocks", true);
        builder.pop();
        builder.push("ambush");
        AMBUSH_MULTIPLIER = builder.comment("Attack damage multiplier for an ambush.")
                .defineInRange("multiplier", 2.0D, 0.0D, 100.0D);
        AMBUSH_SLEEPER_MULTIPLIER = builder.comment("Attack damage multiplier when the target slept in the source bed.")
                .defineInRange("sleeperMultiplier", 4.0D, 0.0D, 100.0D);
        builder.pop();
        // owner 2026-11-25 (design 0.6.4): Make Dinosaur is a channel on every target, by its class
        builder.push("makeDinosaur");
        builder.push("channel");
        CHANNEL_REACH = builder
                .comment("How near the target must stay under the crosshair while Make Dinosaur channels, in blocks.")
                .defineInRange("reachBlocks", 3.0D, 1.0D, 16.0D);
        CHANNEL_STILL_BLOCKS = builder
                .comment("How far the user may drift where he must stand still, in blocks.")
                .defineInRange("stillBlocks", 0.3D, 0.0D, 4.0D);
        CHANNEL_BREAK_COOLDOWN_TICKS = builder
                .comment("The cooldown a broken or released channel starts, in ticks, so tapping the key cannot probe for"
                        + " free.")
                .defineInRange("breakCooldownTicks", 20, 0, 1200);
        SMALL_CHANNEL = defineChannel(builder, "smallTargets", 1.0D, 1.0D, 10, 60, 20, 10, false);
        MEDIUM_CHANNEL = defineChannel(builder, "mediumTargets", 2.0D / 3.0D, 2.0D, 20, 160, 40, 20, false);
        LARGE_CHANNEL = defineChannel(builder, "largeTargets", 1.0D / 3.0D, 4.0D, 40, 400, 80, 40, true);
        builder.pop();
        // owner 2026-11-25: 「視使用對象不同而消耗不同，同時不同種類的轉化有上限，但可以隨覺悟進化而增加」
        builder.push("costs");
        UNCOMMON_COST_FACTOR = builder
                .comment("How much more an uncommon object costs (rare and epic ones are refused).")
                .defineInRange("uncommonFactor", 1.5D, 1.0D, 10.0D);
        Map<CostClass, CostSettings> costs = new EnumMap<>(CostClass.class);
        for (CostClass costClass : CostClass.values()) {
            builder.push(costClass.id());
            costs.put(costClass, new CostSettings(
                    builder.comment("The stamina a conversion of this class costs, paid when it succeeds.")
                            .defineInRange("stamina", costClass.defaultStamina(), 0.0D, 1000.0D),
                    builder.comment("How many live dinosaurs of this class a user may have at Resolve 0.")
                            .defineInRange("cap", costClass.defaultCap(), 0, 1000),
                    builder.comment("The Resolve levels (1-4) at which the cap grows by one.")
                            .defineListAllowEmpty("capRises", costClass.defaultRises(), () -> 1,
                                    value -> value instanceof Integer level && level >= 1 && level <= 4)));
            builder.pop();
        }
        COSTS = Map.copyOf(costs);
        builder.pop();
        builder.pop();
        SPEC = builder.build();
    }

    private static DinosaurSettings defineDinosaur(ModConfigSpec.Builder builder, String id,
            ModConfigSpec.IntValue virusTicks, double health, double damage, double speed, double minScale, double maxScale) {
        builder.push(id);
        DinosaurSettings settings = new DinosaurSettings(virusTicks,
                builder.defineInRange("baseHealth", health, 1.0D, 1024.0D),
                builder.defineInRange("baseAttackDamage", damage, 0.0D, 2048.0D),
                builder.defineInRange("baseMovementSpeed", speed, 0.0D, 1024.0D),
                builder.defineInRange("minSourceScale", minScale, 0.01D, 1024.0D),
                builder.defineInRange("maxSourceScale", maxScale, 0.01D, 1024.0D));
        builder.pop();
        return settings;
    }

    private static ChannelSettings defineChannel(ModConfigSpec.Builder builder, String id, double gate,
            double ticksPerHealth, int minTicks, int maxTicks, int placedTicks, int carriedTicks, boolean standStill) {
        builder.push(id);
        ChannelSettings settings = new ChannelSettings(
                builder.comment("A creature of this size must be under this share of its maximum health (1: any).")
                        .defineInRange("gate", gate, 0.0D, 1.0D),
                builder.comment("Channel ticks per point of the creature's remaining health.")
                        .defineInRange("ticksPerHealth", ticksPerHealth, 0.0D, 100.0D),
                builder.comment("The shortest channel on a creature, in ticks.")
                        .defineInRange("minTicks", minTicks, 0, 12000),
                builder.comment("The longest channel on a creature, in ticks.")
                        .defineInRange("maxTicks", maxTicks, 0, 12000),
                builder.comment("The channel on a placed object of this size, in ticks.")
                        .defineInRange("placedTicks", placedTicks, 0, 12000),
                builder.comment("The channel on a carried object of this size, in ticks.")
                        .defineInRange("carriedTicks", carriedTicks, 0, 12000),
                builder.comment("Whether the user must stand still on a creature or placed object of this size.")
                        .define("standStill", standStill));
        builder.pop();
        return settings;
    }

    /** What a Make Dinosaur class costs and its cap (MakeDinosaurCosts). */
    public record CostSettings(ModConfigSpec.DoubleValue stamina, ModConfigSpec.IntValue cap,
            ModConfigSpec.ConfigValue<List<? extends Integer>> capRises) {}

    /** Make Dinosaur's channel on targets of one size class (ChannelRules). */
    public record ChannelSettings(ModConfigSpec.DoubleValue gate, ModConfigSpec.DoubleValue ticksPerHealth,
            ModConfigSpec.IntValue minTicks, ModConfigSpec.IntValue maxTicks, ModConfigSpec.IntValue placedTicks,
            ModConfigSpec.IntValue carriedTicks, ModConfigSpec.BooleanValue standStill) {}

    public record DinosaurSettings(ModConfigSpec.IntValue virusTicks, ModConfigSpec.DoubleValue health,
            ModConfigSpec.DoubleValue attackDamage, ModConfigSpec.DoubleValue speed,
            ModConfigSpec.DoubleValue minScale, ModConfigSpec.DoubleValue maxScale) {}

    private ScaryMonstersConfig() {}
}
