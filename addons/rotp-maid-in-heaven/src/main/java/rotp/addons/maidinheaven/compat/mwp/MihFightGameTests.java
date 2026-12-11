package rotp.addons.maidinheaven.compat.mwp;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.AFTER_SHOW;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAGICIANS_RED;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAID_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.OWNER_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.STAR_PLATINUM;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.WHITESNAKE;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.checkFrom;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.disconnect;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.give;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.maid;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.recorder;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.stand;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.ops.MihCombatTake;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.blockentity.MeltHeartBlockEntity;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.api.stand.StandSlots;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandTuning;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihFightGameTests {
    private static final String MOD = MaidInHeavenAddon.MOD_ID;
    private static final String BATCH = "mih_fight";
    private static final ResourceLocation ATTACK_JOB =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "attack");
    private static final ResourceLocation CRAZY_DIAMOND =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");

    private MihFightGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_fight_tactic_probe")
    public static void fightOffSuppressesBothThinkRoutesAndSummons(GameTestHelper helper) {
        try (Fight fight = new Fight(helper, true)) {
            Mob target = fight.creature(3, 0);
            fight.attackJob(target);
            MobStandTactic original = MobStandTactics.forStand(WHITESNAKE);
            int[] calls = new int[2];
            MobStandTactic probe = context -> {
                if (context.mob() == fight.maid) {
                    calls[context.inCombat() ? 0 : 1]++;
                    return true;
                }
                return original.think(context);
            };
            helper.assertTrue(original != null && MobStandTactics.unregister(WHITESNAKE, original),
                    "Fixture could not replace the installed Whitesnake tactic");
            try {
                helper.assertTrue(MobStandTactics.register(WHITESNAKE, probe), "Fixture could not install its tactic probe");
                fight.tickGoal(40);
                helper.assertTrue(!fight.power.isSummoned() && calls[0] == 0,
                        "Fight off allowed a Stand summon or reached the combat tactic");
                fight.brainTarget(null);
                fight.tickGoal(40);
                helper.assertTrue(calls[1] == 0, "Fight off reached the idle tactic");
                fight.toggle();
                fight.tickGoal(40);
                helper.assertTrue(calls[1] > 0, "The idle tactic probe could not observe the enabled route");
                fight.brainTarget(target);
                fight.tickGoal(40);
                helper.assertTrue(fight.power.isSummoned() && calls[0] > 0, "Fight on did not reach the combat tactic");
            }
            finally {
                MobStandTactics.unregister(WHITESNAKE, probe);
                MobStandTactics.register(WHITESNAKE, original);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void fightKeepsHerOwnFacingAndBrainAcrossJobs(GameTestHelper helper) {
        try (Fight fight = new Fight(helper, true)) {
            Mob target = fight.creature(3, 0);
            fight.attackJob(target);
            fight.toggle();
            fight.maid.setYRot(90);
            float yaw = fight.maid.getYRot();
            Vec3 origin = fight.maid.position();
            fight.tickGoal(1);
            helper.assertTrue(!fight.maid.getLookControl().isLookingAtTarget() && fight.maid.getYRot() == yaw
                    && fight.maid.position().equals(origin) && fight.maid.getNavigation().isDone()
                    && fight.maid.getTarget() == target, "The Stand goal changed the maid's aim, movement or native brain");
            helper.assertTrue(fight.power.isSummoned() && MobStandAI.standOnly(fight.maid),
                    "Fight on did not start a Stand-only fight in the attack job");
            fight.maid.setTask(TaskManager.getIdleTask());
            helper.assertTrue(DiscBackpack.fight(fight.maid) && MobStandAI.use(fight.maid) == MobStandAI.Use.ALLOW
                    && MobStandAI.standOnly(fight.maid), "The fight policy was lost when her job changed");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void herAttackJobTargetWinsOverTheRecentAttacker(GameTestHelper helper) {
        try (Fight fight = new Fight(helper, true)) {
            Mob target = fight.creature(3, 0);
            Mob attacker = fight.creature(0, 3);
            fight.attackJob(target);
            fight.hit(attacker, 1);
            fight.toggle();
            helper.assertTrue(MobStandAI.target(fight.maid) == target, "Her recent attacker displaced the attack job's target");
            fight.brainTarget(null);
            helper.assertTrue(MobStandAI.target(fight.maid) == attacker, "No retaliation target when the attack brain had none");
            helper.assertTrue(fight.maid.getTarget() == null, "Retaliation wrote the attacker into the maid's brain");
            fight.maid.setTask(TaskManager.getIdleTask());
            fight.brainTarget(target);
            helper.assertTrue(MobStandAI.target(fight.maid) == attacker, "An idle maid's stale brain target displaced retaliation");
        }
        helper.succeed();
    }

    // UF4-CG-D07: whomever her attack job or a blow points her at, her Stands never fight her owner, a creature of his or
    // a player who never fought her (PvP on, as on a LAN world); a player who hit her they do
    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void herStandsTakeNoFriendOrPeacefulPlayerForTheirFight(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        ServerPlayer visitor = null;
        try (Fight fight = new Fight(helper, true)) {
            visitor = recorder(helper, "fight-peaceful-visitor", MAID_AT.add(-3, 0, 0));
            Mob husk = fight.creature(3, 0);
            Wolf wolf = helper.spawn(EntityType.WOLF, MAID_AT.add(0, 0, -3));
            fight.creatures.add(wolf);
            wolf.setNoAi(true);
            wolf.setTame(true, false);
            wolf.setOwnerUUID(fight.owner.getUUID());
            CreatureBonds.invalidate(wolf);
            fight.toggle();
            fight.attackJob(fight.owner);
            helper.assertTrue(MobStandAI.target(fight.maid) == null, "Her attack job set her Stands on her owner");
            fight.brainTarget(wolf);
            helper.assertTrue(MobStandAI.target(fight.maid) == null, "Her attack job set her Stands on her owner's wolf");
            fight.brainTarget(visitor);
            helper.assertTrue(MobStandAI.target(fight.maid) == null,
                    "Her attack job set her Stands on a player who never fought her");
            fight.brainTarget(null);
            fight.hit(husk, 1);
            helper.assertTrue(MobStandAI.target(fight.maid) == husk, "Fixture: the husk's blow gave her no fight");
            fight.maid.invulnerableTime = 0;
            fight.maid.hurt(helper.getLevel().damageSources().playerAttack(fight.owner), 1);
            helper.assertTrue(MobStandAI.target(fight.maid) == husk, "A blow of her owner's turned her Stands from the husk");
            fight.maid.invulnerableTime = 0;
            helper.assertTrue(fight.maid.hurt(helper.getLevel().damageSources().playerAttack(visitor), 1),
                    "Fixture damage of the visitor did not land");
            helper.assertTrue(MobStandAI.target(fight.maid) == visitor, "Her Stands spared a player who hit her");
        }
        finally {
            if (visitor != null) {
                disconnect(visitor);
            }
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    // UF4-CG-D07 F2 and the owner's self-defence decision: with PvP off her Stands take a creature of a player her owner
    // may not harm only once its blow hurt her side (OwnerCombatMemory#landedAttackRecently: her, her owner or another
    // creature of his), for her own fight and her attack job alike; never one that bit someone else only, one whose blow
    // hurt no one (turned away by a hurt cooldown, or by the core's friendly-fire guard: with PvP off her owner is the
    // stranger's friend), or one that is only her owner's fight. With PvP on a creature that hit her is one like any other.
    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_fight_pvp")
    public static void herStandsTakeNoCreatureOfAPlayerHerOwnerMayNotHarmForTheirFight(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        ServerPlayer stranger = null;
        try (Fight fight = new Fight(helper, true)) {
            stranger = recorder(helper, "fight-protected-stranger", MAID_AT.add(-3, 0, 0));
            Wolf bitHer = tamed(fight, stranger, 0);
            Wolf bitOwner = tamed(fight, stranger, 1);
            Wolf bitPet = tamed(fight, stranger, 2);
            Wolf bitCow = tamed(fight, stranger, -1);
            Wolf fought = tamed(fight, stranger, -2);
            Wolf turnedAway = tamed(fight, stranger, -3);
            Wolf pet = tamed(fight, fight.owner, 3);
            Cow cow = helper.spawn(EntityType.COW, MAID_AT.add(-4, 0, 3));
            fight.creatures.add(cow);
            cow.setNoAi(true);
            fight.toggle();
            server.setPvpAllowed(false);
            fight.hit(bitHer, 1);
            var damage = helper.getLevel().damageSources();
            helper.assertTrue(pet.hurt(damage.mobAttack(bitPet), 1) && cow.hurt(damage.mobAttack(bitCow), 1)
                    && fought.hurt(damage.playerAttack(fight.owner), 1),
                    "Fixture: a bite on her owner's wolf or on the cow, or her owner's blow on a wolf, did not land");
            // the wolf's blow on her owner passes a new player's spawn protection, so only the friendly-fire guard stops it
            DamageSource pastSpawnProtection = new DamageSource(helper.getLevel().registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.GENERIC_KILL), bitOwner);
            helper.assertTrue(CreatureBonds.isFriendlyFire(bitOwner, fight.owner) && !fight.owner.hurt(pastSpawnProtection, 1)
                    && !pet.hurt(damage.mobAttack(turnedAway), 1),
                    "Fixture: with PvP off the friendly-fire guard let a stranger's wolf's blow on her owner through, or his "
                            + "wolf's hurt cooldown a bite no harder");
            helper.assertTrue(!fight.owner.canHarmPlayer(stranger)
                    && CreatureBonds.relation(fight.maid, bitHer) == Relation.HOSTILE
                    && CreatureBonds.relation(fight.maid, fought) == Relation.HOSTILE,
                    "Fixture: with PvP off the stranger is not protected, or a wolf that bit her or her owner's fight "
                            + "not hostile");
            List<String> wrong = new ArrayList<>();
            if (MobStandAI.target(fight.maid) != bitHer) {
                wrong.add("her fight with the wolf that bit her: " + MobStandAI.target(fight.maid));
            }
            fight.attackJob(bitOwner);
            if (MobStandAI.target(fight.maid) == bitOwner) {
                wrong.add("her attack job took the wolf whose blow on her owner the friendly-fire guard turned away");
            }
            fight.brainTarget(bitPet);
            if (MobStandAI.target(fight.maid) != bitPet) {
                wrong.add("her attack job on the wolf that bit his wolf: " + MobStandAI.target(fight.maid));
            }
            fight.brainTarget(bitCow);
            if (MobStandAI.target(fight.maid) == bitCow) {
                wrong.add("her attack job took the wolf that bit a cow only");
            }
            fight.brainTarget(fought);
            if (MobStandAI.target(fight.maid) == fought) {
                wrong.add("her attack job took the wolf that is only her owner's fight");
            }
            fight.brainTarget(turnedAway);
            if (MobStandAI.target(fight.maid) == turnedAway) {
                wrong.add("her attack job took the wolf whose bite his wolf's hurt cooldown turned away");
            }
            helper.assertTrue(wrong.isEmpty(), "With PvP off her Stands do not answer a creature of a player her owner may "
                    + "not harm as only one that hurt her side may be taken: " + wrong);
            fight.brainTarget(null);
            fight.maid.setTask(TaskManager.getIdleTask());
            server.setPvpAllowed(true);
            helper.assertTrue(MobStandAI.target(fight.maid) == bitHer, "With PvP on her Stands left the wolf that hit her");
        }
        finally {
            if (stranger != null) {
                disconnect(stranger);
            }
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    // Touhou Little Maid 1.5.3's EntityMaid#actuallyHurt returns before CommonHooks#onLivingDamagePost when her absorption
    // took a blow whole, so no LivingDamageEvent.Post: the core does not count the bite as landed and her direct answer
    // (MihCombatTarget#onDamaged) never hears of it. With PvP off a stranger's wolf whose bite only took her absorption
    // stays protected on both paths alike: she does not answer it, nor does her attack job take it (the owner's ruling,
    // R773 round seven). Her next bite that takes health is answered.
    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_fight_absorbed")
    public static void tlmPostsNoDamageForABiteHerAbsorptionTookWholeSoNeitherPathTakesTheWolf(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        ServerPlayer stranger = null;
        List<Float> posted = new ArrayList<>();
        try (Fight fight = new Fight(helper, true)) {
            stranger = recorder(helper, "fight-absorbed-stranger", MAID_AT.add(-3, 0, 0));
            Wolf biter = tamed(fight, stranger, 0);
            fight.toggle();
            fight.maid.setTask(TaskManager.getIdleTask());
            server.setPvpAllowed(false);
            fight.maid.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 0));
            float health = fight.maid.getHealth();
            float absorption = fight.maid.getAbsorptionAmount();
            Consumer<LivingDamageEvent.Post> onMaid = event -> {
                if (event.getEntity() == fight.maid) {
                    posted.add(event.getNewDamage());
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LivingDamageEvent.Post.class, onMaid);
            boolean landed;
            try {
                landed = fight.maid.hurt(helper.getLevel().damageSources().mobAttack(biter), 1);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(onMaid);
            }
            helper.assertTrue(landed && fight.maid.getHealth() == health && fight.maid.getAbsorptionAmount() < absorption,
                    "Fixture: the wolf's bite did not land on her absorption only");
            helper.assertTrue(posted.isEmpty(), "Premise: Touhou Little Maid posted LivingDamageEvent.Post for a bite her "
                    + "absorption took whole " + posted + "; her direct answer (MihCombatTarget#onDamaged) and the core's "
                    + "landed blows must be looked at again");
            List<String> wrong = new ArrayList<>();
            if (!CreatureBonds.isProtectedCreature(fight.maid, biter)) {
                wrong.add("the core counted the bite as landed");
            }
            if (MobStandAI.target(fight.maid) == biter) {
                wrong.add("she answered the wolf");
            }
            fight.attackJob(biter);
            if (MobStandAI.target(fight.maid) == biter) {
                wrong.add("her attack job took the wolf");
            }
            helper.assertTrue(wrong.isEmpty(), "With PvP off a stranger's wolf whose bite only took her absorption (no "
                    + "LivingDamageEvent.Post from Touhou Little Maid) is not left alone on both paths alike: " + wrong);
        }
        finally {
            if (stranger != null) {
                disconnect(stranger);
            }
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    // a still wolf tamed to the player, in the row north of her
    private static Wolf tamed(Fight fight, Player owner, int x) {
        Wolf wolf = fight.helper.spawn(EntityType.WOLF, MAID_AT.add(x, 0, -3));
        fight.creatures.add(wolf);
        wolf.setNoAi(true);
        wolf.setTame(true, false);
        wolf.setOwnerUUID(owner.getUUID());
        CreatureBonds.invalidate(wolf);
        return wolf;
    }

    // UF4-CG-D07 F1: the melt her Whitesnake leaves on the ground, hers as its drop leaves it
    // (MeltHeartProjectile#breakProjectile), spares her owner and a visitor who never fought her standing in it, as her
    // Stands' blows spare them; the husk she fights in it is slowed, blinded and hurt, by her Stand's damage share
    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_fight_melt", timeoutTicks = MELT_AT + 40)
    public static void herMeltSparesHerOwnerAndAVisitorButNotTheHuskSheFights(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        StandTuning tuning = WhitesnakeAddon.WHITESNAKE.get().getTuning();
        List<BlockPos> melts = new ArrayList<>();
        ServerPlayer[] visitor = {null};
        boolean[] restored = {false};
        Runnable restore = () -> {
            if (restored[0]) {
                return;
            }
            restored[0] = true;
            tuning.restoreDefaults();
            for (BlockPos at : melts) {
                level.removeBlock(at, false);
            }
            if (visitor[0] != null) {
                disconnect(visitor[0]);
            }
            server.setPvpAllowed(pvp);
        };
        try {
            delayed(helper, true, MAID_AT.add(2, 0, 0), fight -> {
                fight.onClose = restore;
                visitor[0] = recorder(helper, "fight-melt-visitor", MAID_AT.add(4, 0, 0));
                Mob husk = fight.creature(-2, 3);
                fight.hit(husk, 1);
                fight.toggle();
                fight.finish(MELT_AT, () -> {
                    helper.assertTrue(MobStandAI.standOnly(fight.maid) && MobStandAI.target(fight.maid) == husk
                            && WhitesnakeAddon.holdsWhitesnakeSkill(fight.maid, "melt_your_heart"),
                            "Fixture: she is not fighting the husk with her Stands, or her Whitesnake has no melt");
                    JsonObject half = new JsonObject();
                    half.addProperty("damageVsMobs", 50);
                    tuning.applyConfig(half);
                    List<String> wrong = new ArrayList<>();
                    for (LivingEntity being : List.of(fight.owner, visitor[0], husk)) {
                        BlockPos at = BlockPos.containing(being.position());
                        helper.assertTrue(level.getBlockState(at).isAir(),
                                "Fixture: no room for the melt under " + being.getName().getString());
                        level.setBlockAndUpdate(at, WhitesnakeAddon.MELT_HEART_BLOCK.get().defaultBlockState());
                        melts.add(at);
                        helper.assertTrue(level.getBlockEntity(at) instanceof MeltHeartBlockEntity,
                                "Fixture: no melt under " + being.getName().getString());
                        ((MeltHeartBlockEntity) level.getBlockEntity(at)).initialize(fight.maid.getUUID());
                        if (being instanceof ServerPlayer player) {
                            helper.assertTrue(player.hurt(level.damageSources().magic(), 0.5F),
                                    "Fixture: the spawn protection of " + player.getName().getString() + " is not over");
                            player.setHealth(player.getMaxHealth());
                        }
                        being.invulnerableTime = 0;
                        float health = being.getHealth();
                        // what Entity#checkInsideBlocks does each tick for one who stands in it
                        level.getBlockState(at).entityInside(level, at, being);
                        float lost = health - being.getHealth();
                        boolean touched = being.hasEffect(MobEffects.BLINDNESS)
                                || being.hasEffect(MobEffects.MOVEMENT_SLOWDOWN);
                        if (being == husk ? Math.abs(lost - 0.25F) > 1.0E-4F || !being.hasEffect(MobEffects.BLINDNESS)
                                : lost != 0.0F || touched) {
                            wrong.add(being.getName().getString() + " lost " + lost + (touched ? ", blinded or slowed" : ""));
                        }
                    }
                    helper.assertTrue(wrong.isEmpty(), "Her melt hurt, blinded or slowed her owner or the visitor, or spared"
                            + " the husk or hurt it by other than her Stand's damage share (0.25 at 50 %): " + wrong);
                    // what her melt's clients are told to let through: her owner, and the visitor her Stands may not strike
                    List<UUID> both = new ArrayList<>(List.of(fight.owner.getUUID(), visitor[0].getUUID()));
                    Collections.sort(both);
                    for (BlockPos at : melts) {
                        List<UUID> listed = level.getBlockEntity(at) instanceof MeltHeartBlockEntity melt
                                ? melt.sparedPlayers() : List.of();
                        helper.assertTrue(listed.equals(both), "Her melt at " + at.toShortString()
                                + " lists for its clients " + listed + ", not her owner and the visitor " + both);
                    }
                });
            });
        }
        catch (RuntimeException failure) {
            restore.run();
            throw failure;
        }
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anIdleMaidDoesNotFightAStaleBrainTarget(GameTestHelper helper) {
        try (Fight fight = new Fight(helper, true)) {
            Mob target = fight.creature(3, 0);
            fight.maid.setTask(TaskManager.getIdleTask());
            fight.brainTarget(target);
            fight.toggle();
            fight.tickGoal(40);
            helper.assertFalse(fight.power.isSummoned(), "The idle maid's stale brain target started a Stand fight");
            helper.assertTrue(fight.maid.getTarget() == target, "The Stand goal erased the old native brain target");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 235)
    public static void retaliationFollowsTheLastHitAndExpiresAfterTenSeconds(GameTestHelper helper) {
        delayed(helper, true, fight -> {
            Mob earlier = fight.creature(3, 0);
            Mob latest = fight.creature(0, 3);
            fight.hit(earlier, 1);
            fight.hit(latest, 3);
            fight.toggle();
            helper.assertTrue(MobStandAI.target(fight.maid) == latest, "The latest landed hit did not select its attacker");

            long started = helper.getLevel().getGameTime();
            boolean[] seen = new boolean[2];
            helper.onEachTick(() -> {
                long elapsed = helper.getLevel().getGameTime() - started;
                if (elapsed == 199) {
                    seen[0] = MobStandAI.target(fight.maid) == latest;
                }
                if (elapsed == 200) {
                    seen[1] = MobStandAI.target(fight.maid) == null;
                }
            });
            fight.finish(205, () -> {
                helper.assertTrue(seen[0], "The recent attacker was lost before ten seconds");
                helper.assertTrue(seen[1], "The recent attacker was retained at ten seconds");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 175)
    public static void theBackpackStandJoinsTheFightAndRetractsWhenDisabled(GameTestHelper helper) {
        delayed(helper, true, fight -> {
            Mob target = fight.creature(3, 0);
            fight.attackJob(target);
            DiscBackpack.add(fight.maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
            MihDiscStands.requestTakeUp(fight.maid);
            fight.finish(AFTER_SHOW + 30, () -> {
                StandPower slot = StandSlots.power(fight.maid, 1);
                helper.assertTrue(slot != null && slot.hasPower(), "Fixture did not take up the backpack Stand");
                fight.putAway();
                fight.toggle();
                fight.tickGoal(1);
                helper.assertTrue(fight.power.isSummoned() && slot.isSummoned(), "The backpack Stand did not summon with her own");
                slot.setStamina(slot.getMaxStamina());
                var manifestation = slot.getSummonedStandEntity();
                manifestation.summonLockTicks = 0;
                manifestation.gradualSummonWeaknessTicks = 0;
                fight.tickGoal(59);
                helper.assertTrue(manifestation.getCurStandAction() != null, "The installed goal did not press the backpack Stand");
                fight.toggle();
                fight.tickGoal(40);
                helper.assertFalse(slot.isSummoned(), "Fight off left the backpack Stand summoned");
                helper.assertTrue(slot.hasPower() && DiscBackpack.size(fight.maid) == 1,
                        "Fight off took the held Stand or the disc away");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 120)
    public static void fightOnTakesTheDiscThroughHerLiveStandGoal(GameTestHelper helper) {
        delayed(helper, false, fight -> {
            fight.maid.setTask(MihTask.INSTANCE);
            Mob target = fight.creature(3, 0);
            StandPower targetPower = give(target, CRAZY_DIAMOND);
            fight.hit(target, 1);
            fight.toggle();
            boolean[] played = {false};
            helper.onEachTick(() -> played[0] |= WhitesnakeDiscShows.isPlaying(fight.power.getSummonedStandEntity()));
            fight.finish(85, () -> {
                helper.assertTrue(played[0] && target.isAlive() && !targetPower.hasPower(),
                        "The live Stand goal never took the attacker's Stand through Whitesnake's TAKE");
                helper.assertTrue(DiscBackpack.size(fight.maid) == 1 && CRAZY_DIAMOND.equals(
                        DiscBackpack.standOf(DiscBackpack.get(fight.maid, 0).orElseThrow().disc()).getStandId()),
                        "The live goal did not put the attacker's disc in the backpack");
            });
        });
    }

    // UF4-CG-D08: a maid whose Stand may not come out now (her summon refused, as D4C refuses an unconscious Love Train
    // vessel's) has it called out for no show: her take in a fight does not start, her take-up of a disc Stand and her
    // owner's extraction move the Stands without one
    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = AFTER_SHOW + 40)
    public static void aMaidWhoseStandMayNotComeOutCallsItForNoShow(GameTestHelper helper) {
        refuseSummons();
        delayed(helper, true, fight -> {
            UUID maidId = fight.maid.getUUID();
            REFUSED_SUMMONS.add(maidId);
            fight.onClose = () -> REFUSED_SUMMONS.remove(maidId);
            List<String> seen = new ArrayList<>();
            helper.onEachTick(() -> {
                for (StandPower power : StandSlots.powers(fight.maid)) {
                    if (power.isSummoned()) {
                        seen.add("t" + helper.getTick() + " slot " + power.getSlot());
                    }
                }
            });
            Mob husk = fight.creature(3, 0);
            StandPower huskPower = give(husk, CRAZY_DIAMOND);
            fight.hit(husk, 1);
            fight.toggle();
            helper.assertTrue(!MihCombatTake.think(fight.maid, husk, fight.power, true) && !fight.power.isSummoned()
                    && huskPower.hasPower(), "Her take in a fight called out a Stand she may not summon");
            DiscBackpack.add(fight.maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
            MihDiscStands.requestTakeUp(fight.maid);
            fight.finish(AFTER_SHOW, () -> {
                StandPower slot = StandSlots.power(fight.maid, 1);
                helper.assertTrue(slot != null && slot.hasPower() && seen.isEmpty(),
                        "Her take-up of the disc Stand went otherwise than at once without a show: " + seen);
                give(fight.owner, MAGICIANS_RED);
                MihOperations.clearClickGuard(fight.maid);
                helper.assertTrue(MihOperations.extract(fight.owner, fight.maid) && !fight.power.isSummoned()
                        && !MihMaids.hasStand(fight.owner),
                        "Her owner's extraction called out a Stand she may not summon, or did not move his at once");
            });
        });
    }

    private static final Set<UUID> REFUSED_SUMMONS = ConcurrentHashMap.newKeySet();
    private static boolean summonsRefused;

    // a summon refused as D4C refuses an unconscious Love Train vessel's
    private static synchronized void refuseSummons() {
        if (!summonsRefused) {
            summonsRefused = true;
            StandSummonCommandBlockers.register(MaidInHeavenAddon.id("gametest_refused_summon"),
                    (user, power, summoning) -> summoning && REFUSED_SUMMONS.contains(user.getUUID()));
        }
    }

    // UF4-CG-D07 as it was played: fight on, her own AI running her Stand goal, Whitesnake and a Star Platinum disc
    // Stand, her owner two blocks east, on her look, who bumps her once, a visitor who never hit her between her and the
    // husk that hit her, two west and three south; she faces her owner, as her idle job leaves her, her Stands get their
    // stamina back as between two rounds, and PvP is on as on a LAN world
    @GameTest(template = "empty", templateNamespace = MOD, batch = BYSTANDERS, timeoutTicks = 640)
    public static void herStandsFightTheHuskButNeverHitHerOwnerOrAVisitor(GameTestHelper helper) {
        Bystanders scene = new Bystanders(helper);
        boolean scheduled = false;
        try {
            scene.fight.hit(scene.husk, 1);
            scene.fight.toggle();
            helper.onEachTick(scene::tick);
            scene.fight.finish(BYSTANDER_TICKS, () -> {
                helper.assertTrue(scene.bumped, "Fixture: her owner's bump never landed");
                helper.assertTrue(scene.hurts(scene.fight.owner).isEmpty() && scene.hurts(scene.visitor).isEmpty(),
                        "Her Stands hit her owner " + scene.hurts(scene.fight.owner) + " or the visitor "
                                + scene.hurts(scene.visitor));
                helper.assertTrue(scene.setOnBystander.isEmpty(),
                        "Her Stands were set on her owner or the visitor: " + scene.setOnBystander);
                helper.assertTrue(scene.aimedAtHusk
                        && scene.hurts(scene.husk).stream().anyMatch(hurt -> hurt.contains("stand=")),
                        "Her Stands were never aimed at or never hit the husk that hit her: " + scene.hurts(scene.husk));
            });
            scheduled = true;
        }
        finally {
            if (!scheduled) {
                scene.fight.close();
            }
        }
    }

    private static void delayed(GameTestHelper helper, boolean still, Consumer<Fight> schedule) {
        delayed(helper, still, OWNER_AT, schedule);
    }

    private static void delayed(GameTestHelper helper, boolean still, Vec3 ownerAt, Consumer<Fight> schedule) {
        Fight fight = new Fight(helper, still, ownerAt);
        boolean scheduled = false;
        try {
            schedule.accept(fight);
            scheduled = true;
        }
        finally {
            if (!scheduled) {
                fight.close();
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void aMaidWithPearlJamInHerSecondSlotHealsHerOwner(GameTestHelper helper) {
        try (Fight fight = new Fight(helper, true)) {
            ResourceLocation pearlJam = ResourceLocation.fromNamespaceAndPath("rotp_pj", "pearl_jam");
            ResourceLocation slotOwner = ResourceLocation.fromNamespaceAndPath(MOD, "support_test");
            helper.assertTrue(StandSlots.enable(fight.maid, slotOwner, 1)
                            && StandPowerTransitions.insert(StandSlots.power(fight.maid, 1),
                                    new StandInstance(stand(pearlJam))).applied(),
                    "Fixture could not give the maid Pearl Jam in the second slot");
            helper.assertTrue(CreatureBonds.isBondedTo(fight.maid, fight.owner.getUUID()),
                    "Fixture maid was not bonded to her owner");
            fight.owner.setHealth(8);
            if (!DiscBackpack.fight(fight.maid)) {
                fight.toggle();
            }
            Vec3 before = fight.maid.position();
            fight.tickGoal(20);
            helper.assertTrue(fight.owner.getHealth() == 12 && fight.maid.position().equals(before),
                    "The maid's second-slot Pearl Jam did not heal her owner without moving");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 170)
    public static void goldExperienceRegeneratesAMaidOfTheSameOwner(GameTestHelper helper) {
        delayed(helper, true, fight -> {
            var goldExperience = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gold_experience");
            fight.giveSupport(goldExperience);
            var ally = maid(helper, fight.owner, MAID_AT.add(2, 0, 0), true);
            ally.guiOpening = true;
            fight.creatures.add(ally);
            helper.assertTrue(CreatureBonds.isBondedTo(ally, fight.owner.getUUID()),
                    "Fixture patient was not bonded to the same owner");
            ally.setHealth(8);
            fight.owner.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 400));
            Vec3 before = fight.maid.position();

            helper.onEachTick(fight::tickStillMaidGoal);
            fight.finish(150, () -> {
                helper.assertTrue(ally.hasEffect(MobEffects.REGENERATION) && ally.getHealth() >= 12,
                        "The maid's Gold Experience did not regenerate another maid of her owner after its initial heal");
                helper.assertTrue(fight.owner.getHealth() == fight.owner.getMaxHealth()
                                && fight.maid.position().equals(before),
                        "Supporting the other maid changed the owner's health or moved the caster");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 170)
    public static void pearlJamServesHerOwnerFromHerBackpack(GameTestHelper helper) {
        delayed(helper, true, fight -> {
            var pearlJam = ResourceLocation.fromNamespaceAndPath("rotp_pj", "pearl_jam");
            var dish = BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                    ResourceLocation.fromNamespaceAndPath("rotp_pj", "pearl_jam_dish"));
            helper.assertTrue(dish != null, "Fixture could not find Pearl Jam's dish component");
            fight.giveSupport(pearlJam);
            var backpack = fight.maid.getAvailableBackpackInv();
            backpack.setStackInSlot(0, new ItemStack(Items.COOKED_BEEF, 2));
            fight.owner.setHealth(13);
            fight.owner.getFoodData().setFoodLevel(16);
            Vec3 before = fight.maid.position();

            helper.onEachTick(fight::tickStillMaidGoal);
            fight.finish(150, () -> {
                List<ItemStack> dishes = fight.owner.getInventory().items.stream()
                        .filter(stack -> stack.has(dish)).toList();
                helper.assertTrue(dishes.size() == 1 && dishes.getFirst().is(Items.COOKED_BEEF)
                                && dishes.getFirst().getCount() == 1,
                        "Pearl Jam did not serve one prepared steak in the owner's inventory");
                ItemStack remaining = backpack.getStackInSlot(0);
                helper.assertTrue(remaining.is(Items.COOKED_BEEF) && remaining.getCount() == 1 && !remaining.has(dish),
                        "Pearl Jam did not consume precisely one plain ingredient from the maid's backpack");
                helper.assertTrue(fight.owner.getHealth() == 13 && fight.maid.position().equals(before),
                        "Serving a dish directly healed the owner or moved the maid");
            });
        });
    }

    private static final class Fight implements AutoCloseable {
        final GameTestHelper helper;
        final ServerPlayer owner;
        final EntityMaid maid;
        final StandPower power;
        final StandPowerMobGoal goal;
        final List<Mob> creatures = new ArrayList<>();
        private RuntimeException failure;
        Runnable onClose;

        Fight(GameTestHelper helper, boolean still) {
            this(helper, still, OWNER_AT);
        }

        Fight(GameTestHelper helper, boolean still, Vec3 ownerAt) {
            this.helper = helper;
            owner = recorder(helper, "fight-owner", ownerAt);
            maid = maid(helper, owner, MAID_AT, still);
            maid.guiOpening = true;
            power = give(maid, WHITESNAKE);
            goal = maid.goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal)
                    .filter(StandPowerMobGoal.class::isInstance).map(StandPowerMobGoal.class::cast)
                    .findFirst().orElseThrow(() -> new IllegalStateException("No production Stand goal on the maid"));
        }

        Mob creature(int x, int z) {
            Mob mob = helper.spawn(EntityType.HUSK, MAID_AT.add(x, 0, z));
            mob.setNoAi(true);
            mob.setNoGravity(true);
            creatures.add(mob);
            return mob;
        }

        void attackJob(LivingEntity target) {
            maid.setTask(TaskManager.findTask(ATTACK_JOB).orElseThrow());
            brainTarget(target);
        }

        void brainTarget(LivingEntity target) {
            if (target == null) {
                maid.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            }
            else {
                maid.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
            }
        }

        void hit(Mob attacker, int amount) {
            helper.assertTrue(maid.hurt(helper.getLevel().damageSources().mobAttack(attacker), amount),
                    "Fixture damage did not land");
        }

        void toggle() {
            helper.assertTrue(MihOperations.toggleFight(owner, maid), "The owner could not toggle fight");
        }

        void tickGoal(int ticks) {
            for (int i = 0; i < ticks; i++) {
                goal.tick();
            }
        }

        void giveSupport(ResourceLocation id) {
            ResourceLocation slotOwner = ResourceLocation.fromNamespaceAndPath(MOD, "support_test");
            helper.assertTrue(StandSlots.enable(maid, slotOwner, 1)
                            && StandPowerTransitions.insert(StandSlots.power(maid, 1),
                                    new StandInstance(stand(id))).applied(),
                    "Fixture could not give the maid a second-slot Stand " + id);
            StandPower support = StandSlots.power(maid, 1);
            support.setStamina(support.getMaxStamina());
            if (!DiscBackpack.fight(maid)) {
                toggle();
            }
        }

        void tickStillMaidGoal() {
            if (!maid.isRemoved()) {
                goal.tick();
            }
        }

        void putAway() {
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(maid, power);
            }
        }

        void finish(int tick, Runnable checks) {
            checkFrom(helper, tick, () -> {
                if (failure != null) {
                    throw failure;
                }
                try {
                    checks.run();
                }
                catch (RuntimeException exception) {
                    failure = exception;
                    throw exception;
                }
                finally {
                    close();
                }
            }, () -> {});
        }

        @Override
        public void close() {
            if (onClose != null) {
                onClose.run();
            }
            StandSlots.unsummonAll(maid);
            putAway();
            maid.discard();
            creatures.forEach(Mob::discard);
            disconnect(owner);
        }
    }

    /** The D07 scene around a {@link Fight}: who each landed hit hurt, with what. */
    private static final class Bystanders {
        final Fight fight;
        final ServerPlayer visitor;
        final Mob husk;
        private final boolean pvp;
        private final List<String> trail = new ArrayList<>();
        private String last = "";
        private boolean rehit;
        private boolean bump;
        boolean bumped;
        boolean aimedAtHusk;
        final List<String> setOnBystander = new ArrayList<>();

        Bystanders(GameTestHelper helper) {
            listenForHurts();
            MinecraftServer server = helper.getLevel().getServer();
            pvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            fight = new Fight(helper, false, MAID_AT.add(2, 0, 0));
            visitor = recorder(helper, "fight-visitor", MAID_AT.add(-1.0D, 0.0D, 1.5D));
            husk = fight.creature(-2, 3);
            fight.onClose = this::close;
            for (Entity watched : List.of(fight.owner, visitor, husk)) {
                HURTS.put(watched.getUUID(), Collections.synchronizedList(new ArrayList<>()));
            }
            try {
                husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0D);
                husk.setHealth(200.0F);
                fight.maid.setTask(MihTask.INSTANCE);
                DiscBackpack.add(fight.maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
                helper.assertTrue(StandSlots.enable(fight.maid, MihDiscStands.SLOTS_OWNER, 1),
                        "Fixture could not allocate her disc slot");
                StandPower slot = StandSlots.power(fight.maid, 1);
                helper.assertTrue(StandPowerTransitions.insert(slot, new StandInstance(stand(STAR_PLATINUM))).applied(),
                        "Fixture could not put Star Platinum in her disc slot");
                fight.power.setStamina(fight.power.getMaxStamina());
                slot.setStamina(slot.getMaxStamina());
            }
            catch (RuntimeException failure) {
                fight.close();
                throw failure;
            }
        }

        void tick() {
            if (fight.maid.isRemoved()) {
                return;
            }
            face(fight.maid, fight.owner);
            // the husk hits her again as her ten seconds of retaliation run out, so she fights the whole time; her Stand's
            // guard may take a blow, so it tries until one lands
            if (fight.helper.getTick() > 0 && fight.helper.getTick() % 190 == 0) {
                rehit = true;
            }
            if (rehit && fight.maid.hurt(fight.helper.getLevel().damageSources().mobAttack(husk), 1)) {
                rehit = false;
            }
            // a bump of her owner's, as he may give her while she fights, is no fight of his
            if (fight.helper.getTick() == BUMP_AT) {
                bump = true;
            }
            if (bump && fight.maid.hurt(fight.helper.getLevel().damageSources().playerAttack(fight.owner), 1)) {
                bump = false;
                bumped = true;
            }
            if (fight.helper.getTick() % 100 == 0) {
                for (StandPower power : StandSlots.powers(fight.maid)) {
                    power.setStamina(power.getMaxStamina());
                }
            }
            watchAims();
            String now = state();
            if (!now.equals(last)) {
                trail.add("t" + fight.helper.getTick() + " " + now);
                last = now;
            }
        }

        // whom her Stand AI and each of her Stands are set on, every tick
        private void watchAims() {
            List<Entity> set = new ArrayList<>();
            set.add(MobStandAI.target(fight.maid));
            for (StandPower power : StandSlots.powers(fight.maid)) {
                StandEntity stand = power.getSummonedStandEntity();
                set.add(stand != null && stand.isAimedByMobAI() ? stand.getMobAITarget() : null);
            }
            for (Entity each : set) {
                aimedAtHusk |= each == husk;
                if ((each == fight.owner || each == visitor) && setOnBystander.size() < 8) {
                    setOnBystander.add("t" + fight.helper.getTick() + " " + each.getName().getString());
                }
            }
        }

        private String state() {
            StringBuilder text = new StringBuilder();
            for (StandPower power : StandSlots.powers(fight.maid)) {
                StandEntity stand = power.getSummonedStandEntity();
                text.append(power.getSlot()).append('=');
                if (stand == null) {
                    text.append(power.isSummoned() ? "out" : "-");
                }
                else {
                    var action = stand.getCurStandAction();
                    text.append(action == null ? "idle" : (action.ability instanceof Ability ability ? ability.name()
                            : String.valueOf(action.ability)) + "/" + action.getPhase());
                    if (action != null) {
                        Entity held = action.getTaskTarget(stand.level()).getEntity();
                        text.append(" tt=").append(held == null ? "-" : held == husk ? "husk" : held.getName().getString());
                    }
                    text.append(" @h").append(Math.round(stand.distanceTo(husk) * 10) / 10.0)
                            .append("/o").append(Math.round(stand.distanceTo(fight.owner) * 10) / 10.0);
                }
                text.append(' ');
            }
            LivingEntity target = MobStandAI.target(fight.maid);
            return text.append("target=").append(target == null ? "none" : target == husk ? "husk"
                    : target.getName().getString()).toString();
        }

        List<String> hurts(Entity victim) {
            List<String> hurts = HURTS.get(victim.getUUID());
            return hurts != null ? List.copyOf(hurts) : List.of();
        }

        void close() {
            for (Entity watched : List.of(fight.owner, visitor, husk)) {
                List<String> hurts = HURTS.remove(watched.getUUID());
                if (hurts != null && !hurts.isEmpty()) {
                    LOGGER.info("D07 hits on {}: {}", watched.getName().getString(), hurts);
                }
            }
            LOGGER.info("D07 her Stands: {}", trail);
            fight.onClose = null;
            disconnect(visitor);
            fight.helper.getLevel().getServer().setPvpAllowed(pvp);
        }
    }

    private static final String BYSTANDERS = "mih_fight_bystanders";
    // about one round as it was played (28 seconds)
    private static final int BYSTANDER_TICKS = 560;
    // her owner's bump, while the husk's first blow still sets her fight
    private static final int BUMP_AT = 100;
    // after a new player's 60 ticks of spawn protection (ServerPlayer#spawnInvulnerableTime), which no blow passes
    private static final int MELT_AT = 70;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final Map<UUID, List<String>> HURTS = new ConcurrentHashMap<>();
    private static boolean hurtListener;

    private static synchronized void listenForHurts() {
        if (hurtListener) {
            return;
        }
        hurtListener = true;
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, event -> {
            List<String> hurts = HURTS.get(event.getEntity().getUUID());
            if (hurts != null && event.getNewDamage() > 0) {
                hurts.add(describe(event.getEntity(), event.getSource(), event.getNewDamage()));
            }
        });
    }

    private static String describe(LivingEntity victim, DamageSource source, float amount) {
        StringBuilder text = new StringBuilder();
        text.append('t').append(victim.level().getGameTime()).append(' ').append(amount).append(' ')
                .append(source.getMsgId());
        for (Entity entity : new Entity[] {source.getDirectEntity(), source.getEntity()}) {
            if (entity instanceof StandEntity stand) {
                var action = stand.getCurStandAction();
                text.append(" stand=").append(stand.getStandType()).append(" action=")
                        .append(action == null ? "none" : action.ability instanceof Ability ability ? ability.name()
                                : String.valueOf(action.ability));
            }
            else if (entity != null) {
                text.append(" by=").append(EntityType.getKey(entity.getType()));
            }
        }
        return text.toString();
    }

    private static void face(Mob mob, Entity target) {
        float yaw = (float) (Mth.atan2(target.getZ() - mob.getZ(), target.getX() - mob.getX()) * Mth.RAD_TO_DEG) - 90.0F;
        mob.setYRot(yaw);
        mob.yRotO = yaw;
        mob.setYHeadRot(yaw);
        mob.yHeadRotO = yaw;
        mob.yBodyRot = yaw;
        mob.yBodyRotO = yaw;
        mob.setXRot(0.0F);
        mob.xRotO = 0.0F;
    }
}
