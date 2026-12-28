package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobSupportInventories;
import rotp.addons.stand_bearing_creatures.entity.goal.MobCreatureAIGameTests;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.gametest.MobStandPoolGameTests;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.Relation;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandStaminaModifiers;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.type.StandType;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportGameTests {
    private static final String BATCH = "mwp_friendly_support";
    private static final ResourceLocation POLICY = ResourceLocation.fromNamespaceAndPath("rotp_mwp", BATCH);
    private static final ResourceLocation PEARL = MobStandAdapters.PEARL_JAM;
    private static final ResourceLocation CREAM = MobStandAdapters.CREAM_STARTER;
    private static final ResourceLocation DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final ResourceLocation GOLD = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gold_experience");
    private static final ResourceLocation STAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final ResourceLocation KING = ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "kingcrimson");
    private static final String FREEZE_STAMINA = "rotp_mwp:support_test_freeze_stamina";
    private static final float TEST_STAMINA_FACTOR = 0.25F;
    private static final String TEST_STAMINA = "rotp_mwp:support_test_stamina";

    private static final Map<Mob, ItemStackHandler> TEST_INVENTORIES = new WeakHashMap<>();

    private static boolean previousPvp;
    private static boolean staminaFactorRegistered;

    private FriendlySupportGameTests() {}

    @BeforeBatch(batch = BATCH)
    public static void enablePvp(ServerLevel level) {
        previousPvp = level.getServer().isPvpAllowed();
        level.getServer().setPvpAllowed(true);
        if (!staminaFactorRegistered) {
            StandStaminaModifiers.registerMaxStamina(POLICY,
                    power -> power.getUser() != null && power.getUser().getPersistentData().getBoolean(TEST_STAMINA) ? TEST_STAMINA_FACTOR : 1.0F);
            StandStaminaModifiers.registerTickGain(POLICY,
                    power -> power.getUser() != null && power.getUser().getPersistentData().getBoolean(FREEZE_STAMINA) ? 0.0F : 1.0F);
            MobSupportInventories.register(POLICY, TEST_INVENTORIES::get);
            staminaFactorRegistered = true;
        }
    }

    @AfterBatch(batch = BATCH)
    public static void restorePvp(ServerLevel level) {
        level.getServer().setPvpAllowed(previousPvp);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void emergencyFriendBeatsOwnerAndLowestRatioWins(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf healer = scene.healer(PEARL);
            ServerPlayer friend = scene.player(1.0, GameType.SURVIVAL, true);
            Wolf pet = scene.pet(2.0);
            scene.owner.setHealth(15);
            friend.setHealth(4);
            pet.getAttribute(Attributes.MAX_HEALTH).setBaseValue(12);
            pet.setHealth(3);
            scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
            helper.assertTrue(CreatureBonds.relation(healer, friend) == Relation.FRIEND
                            && friend.getHealth() / friend.getMaxHealth() < pet.getHealth() / pet.getMaxHealth(),
                    "Fixture: friend and pet are both urgent, and the player has the lower ratio");
            think(healer);
            helper.assertTrue(pet.getHealth() == 3 && friend.getHealth() == 8 && scene.owner.getHealth() == 15,
                    "Pearl Jam did not choose the emergency ally with the lowest health ratio over the owner");
            think(scene.healer(PEARL));
            helper.assertTrue(pet.getHealth() == 7 && scene.owner.getHealth() == 15,
                    "Pearl Jam did not treat an ally at exactly 25 percent as an emergency");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pearlFallbackCleansesAndDoesNotFeed(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf healer = scene.healer(PEARL);
            Wolf pet = scene.pet(2.0);
            pet.setHealth(16);
            scene.owner.getFoodData().setFoodLevel(12);
            scene.owner.getFoodData().setSaturation(0);
            scene.owner.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200));
            scene.owner.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
            scene.owner.addEffect(new MobEffectInstance(MobEffects.BAD_OMEN, 200));
            think(healer);
            helper.assertTrue(scene.owner.getFoodData().getFoodLevel() == 12
                            && scene.owner.getFoodData().getSaturationLevel() == 0,
                    "Pearl Jam's fallback directly restored hunger or saturation");
            helper.assertTrue(scene.owner.hasEffect(MobEffects.BAD_OMEN)
                            && scene.owner.hasEffect(MobEffects.WEAKNESS) != scene.owner.hasEffect(MobEffects.POISON)
                            && pet.getHealth() == 16,
                    "Pearl Jam did not remove exactly one eligible effect while keeping Bad Omen and the ally unchanged");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void woundedFriendBeatsSelfWhenOwnerAtThreshold(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf healer = scene.healer(CREAM);
            Wolf pet = scene.pet(2.0);
            scene.owner.setHealth(16);
            healer.setHealth(10);
            pet.setHealth(16);
            think(healer);
            helper.assertTrue(pet.getHealth() == 22 && healer.getHealth() == 10 && scene.owner.getHealth() == 16,
                    "Cream Starter did not heal the wounded ally before itself at the owner's 80 percent boundary");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void creamCanHealItselfAndDiamondCannot(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf diamond = scene.healer(DIAMOND);
            Wolf cream = scene.healer(CREAM);
            scene.owner.setHealth(17);
            diamond.setHealth(15);
            think(diamond);
            helper.assertTrue(diamond.getHealth() == 15, "Crazy Diamond healed itself");
            diamond.setHealth(diamond.getMaxHealth());
            cream.setHealth(12);
            think(cream);
            helper.assertTrue(cream.getHealth() == 18 && !cream.hasEffect(MobEffects.ABSORPTION),
                    "Cream Starter did not heal itself for six without absorption outside combat");
            cream.setHealth(cream.getMaxHealth());
            Wolf combatCream = scene.healer(CREAM);
            combatCream.setHealth(12);
            scene.mob(EntityType.HUSK, 4).setTarget(combatCream);
            think(combatCream);
            helper.assertTrue(combatCream.getHealth() == 16 && combatCream.hasEffect(MobEffects.ABSORPTION),
                    "Cream Starter did not heal and shield itself in combat");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void rejectsAttackersCreativeSpectatorEnemiesAndCurrentTargets(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf healer = scene.healer(PEARL);
            Wolf attacker = scene.pet(1.0);
            Wolf standTarget = scene.pet(1.5);
            Wolf ownerTarget = scene.pet(1.75);
            ServerPlayer creative = scene.player(1.25, GameType.CREATIVE, true);
            ServerPlayer spectator = scene.player(1.5, GameType.SPECTATOR, true);
            ServerPlayer remoteFriend = scene.player(9, GameType.SURVIVAL, true);
            Wolf friendAttacker = scene.pet(2.25);
            Mob enemy = scene.mob(EntityType.HUSK, 2.5);
            Wolf dead = scene.pet(2.75);
            dead.setHealth(0);
            for (var excluded : List.of(attacker, standTarget, ownerTarget, creative, spectator, friendAttacker, enemy)) {
                excluded.setHealth(2);
            }
            enemy.setTarget(scene.owner);
            long now = helper.getLevel().getGameTime();
            OwnerCombatMemory.recordAttack(scene.owner.getUUID(), attacker.getUUID(), scene.owner.getUUID(), now - 199);
            OwnerCombatMemory.recordAttack(remoteFriend.getUUID(), friendAttacker.getUUID(), remoteFriend.getUUID(), now);
            scene.owner.setLastHurtMob(ownerTarget);
            MobStandAI.setTargetSupplier(healer, POLICY, ignored -> standTarget);
            scene.owner.setHealth(6);
            think(healer);
            helper.assertTrue(scene.owner.getHealth() == 10,
                    "Pearl Jam did not heal the eligible owner after excluding the attacker, modes, enemy and current targets");
            for (var excluded : List.of(attacker, standTarget, ownerTarget, creative, spectator, friendAttacker, enemy)) {
                helper.assertTrue(excluded.getHealth() == 2, "Pearl Jam healed an excluded target: " + excluded);
                excluded.setHealth(excluded.getMaxHealth());
            }
            attacker.setHealth(2);
            OwnerCombatMemory.recordAttack(scene.owner.getUUID(), attacker.getUUID(), scene.owner.getUUID(), now - 200);
            think(scene.healer(PEARL));
            helper.assertTrue(attacker.getHealth() == 6,
                    "The former attacker did not become eligible at the ten-second boundary");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pearlJamInCombatOnlyServesEmergency(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf healer = scene.healer(PEARL);
            Mob enemy = scene.mob(EntityType.HUSK, 2.0);
            scene.owner.setHealth(12);
            scene.owner.getFoodData().setFoodLevel(12);
            healer.setLastHurtByMob(enemy);
            StandPowerMobGoal goal = new StandPowerMobGoal(healer);
            think(goal);
            helper.assertTrue(scene.owner.getHealth() == 12, "Pearl Jam served a non-emergency during recent combat");
            scene.owner.setHealth(7);
            scene.owner.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200));
            think(goal);
            helper.assertTrue(scene.owner.getHealth() == 11 && scene.owner.getFoodData().getFoodLevel() == 12
                            && !scene.owner.hasEffect(MobEffects.WEAKNESS),
                    "Pearl Jam did not heal and cleanse at the 35 percent combat boundary without feeding");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pearlJamNeverSelfHealsOrTreatsBadOmen(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf pearl = scene.healer(PEARL);
            Wolf pet = scene.pet(2);
            scene.owner.addEffect(new MobEffectInstance(MobEffects.BAD_OMEN, 200));
            pearl.setHealth(pearl.getMaxHealth() * 0.60F);
            pet.setHealth(pet.getMaxHealth() * 0.70F);
            StandPowerMobGoal goal = new StandPowerMobGoal(pearl);
            think(goal);
            helper.assertTrue(pearl.getHealth() == pearl.getMaxHealth() * 0.60F
                            && pet.getHealth() == pet.getMaxHealth() * 0.70F
                            && scene.owner.hasEffect(MobEffects.BAD_OMEN),
                    "Pearl Jam ignored a strict self or ally threshold, or removed Bad Omen");
            pearl.setHealth(20);
            think(goal);
            helper.assertTrue(pearl.getHealth() == 20 && scene.owner.hasEffect(MobEffects.BAD_OMEN),
                    "Pearl Jam healed itself below 60 percent or removed Bad Omen");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 310)
    public static void combatMemoryLastsEightSecondsThenClearsForFour(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf pearl = scene.healer(PEARL);
        Mob attacker = scene.mob(EntityType.HUSK, 2);
        FriendlyStandSupport support = new FriendlyStandSupport(pearl);
        helper.assertTrue(attacker.hurt(scene.owner.damageSources().playerAttack(scene.owner), 1), "Fixture's outgoing hit did not land");
        attacker.discard();
        scene.owner.setHealth(12);
        support.think(StandPower.get(pearl), null);
        helper.onEachTick(() -> {
            scene.recenter();
            support.think(StandPower.get(pearl), null);
        });
        float[] before = new float[3];
        helper.runAfterDelay(159, () -> before[0] = scene.owner.getHealth());
        helper.runAfterDelay(239, () -> before[1] = scene.owner.getHealth());
        helper.runAfterDelay(241, () -> {
            scene.owner.setHealth(7);
            Wolf cream = scene.healer(CREAM);
            new FriendlyStandSupport(cream).think(StandPower.get(cream), null);
            before[2] = scene.owner.getHealth();
            scene.owner.setHealth(12);
        });
        helper.runAfterDelay(282, () -> {
            try (scene) {
                helper.assertTrue(before[0] == 12, "An outgoing owner hit stopped blocking Pearl Jam before eight seconds");
                helper.assertTrue(before[1] == 12 && before[2] == 13,
                        "Support did not finish the four-second clearance at the end of twelve seconds");
                helper.assertTrue(scene.owner.getHealth() == 16,
                        "Pearl Jam did not resume ordinary support by the post-combat follow-up window");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void supportRangeAndCombatDoNotMoveTheUser(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf pearl = scene.healer(PEARL);
            Wolf cream = scene.healer(CREAM);
            scene.owner.setHealth(7);
            scene.moveOwner(7.01);
            think(cream);
            helper.assertTrue(scene.owner.getHealth() == 7, "Cream Starter healed beyond seven blocks");
            scene.moveOwner(7);
            Mob enemy = scene.mob(EntityType.HUSK, 8);
            enemy.setTarget(scene.owner);
            MobStandAI.setTargetSupplier(cream, POLICY, ignored -> enemy);
            Vec3 at = cream.position();
            float yaw = cream.getYRot();
            think(cream);
            helper.assertTrue(scene.owner.getHealth() == 11 && cream.position().equals(at) && cream.getYRot() == yaw
                            && cream.getNavigation().isDone() && !cream.getLookControl().isLookingAtTarget(),
                    "Cream Starter did not heal at seven blocks during combat without moving its user");
            scene.moveOwner(8);
            think(pearl);
            helper.assertTrue(scene.owner.getHealth() == 11, "Pearl Jam used non-emergency support in combat");
            scene.owner.setHealth(5);
            scene.moveOwner(8.01);
            think(pearl);
            helper.assertTrue(scene.owner.getHealth() == 5, "Pearl Jam's emergency treatment exceeded eight blocks");
            scene.moveOwner(8);
            think(pearl);
            helper.assertTrue(scene.owner.getHealth() == 9, "Pearl Jam did not heal four at eight blocks in an emergency");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 185)
    public static void anotherHealerWaitsEightSecondsOnlyForTheSameStand(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf first = scene.healer(PEARL);
        Wolf second = scene.healer(PEARL);
        Wolf cream = scene.healer(CREAM);
        scene.owner.setHealth(2);
        think(first);
        float firstHeal = scene.owner.getHealth();
        think(second);
        float blocked = scene.owner.getHealth();
        think(cream);
        float otherType = scene.owner.getHealth();
        float[] before = new float[1];
        helper.runAfterDelay(159, () -> {
            scene.recenter();
            scene.owner.setHealth(4);
            think(second);
            before[0] = scene.owner.getHealth();
        });
        helper.runAfterDelay(160, () -> {
            try (scene) {
                scene.recenter();
                think(second);
                helper.assertTrue(firstHeal == 6 && blocked == 6 && otherType == 12,
                        "Support did not block a second user of the same Stand while allowing another Stand");
                helper.assertTrue(before[0] == 4 && scene.owner.getHealth() == 8,
                        "The recipient did not reopen for the same Stand exactly after eight seconds");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 345)
    public static void pearlJamFallbackCooldownIsSixteenSeconds(GameTestHelper helper) {
        cooldown(helper, PEARL, false, 320, 4, 140);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 345)
    public static void pearlJamCombatCooldownIsSixteenSeconds(GameTestHelper helper) {
        cooldown(helper, PEARL, true, 320, 4, 140);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 265)
    public static void creamStarterPatchCooldownIsTwelveSeconds(GameTestHelper helper) {
        cooldown(helper, CREAM, false, 240, 6, 75);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 225)
    public static void creamStarterShieldCooldownIsTenSeconds(GameTestHelper helper) {
        cooldown(helper, CREAM, true, 200, 4, 90);
    }

    private static void cooldown(GameTestHelper helper, ResourceLocation id, boolean combat, int ticks, float heal,
            int costAtThousand) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.healer(id);
        StandPower power = StandPower.get(healer);
        FriendlyStandSupport support = new FriendlyStandSupport(healer);
        if (combat) {
            scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
        }
        scene.owner.setHealth(4);
        support.think(power, null);
        float initial = scene.owner.getHealth();
        MobEffectInstance shield = scene.owner.getEffect(MobEffects.ABSORPTION);
        boolean correctShield = combat && CREAM.equals(id) ? shield != null && shield.getAmplifier() == 0 && shield.getDuration() == 200
                : shield == null;
        float spent = power.getMaxStamina() - power.getStamina();
        float[] before = new float[1];
        helper.runAfterDelay(ticks - 1, () -> {
            scene.recenter();
            scene.owner.setHealth(4);
            power.setStamina(power.getMaxStamina());
            support.think(power, null);
            before[0] = scene.owner.getHealth();
        });
        helper.runAfterDelay(ticks, () -> {
            try (scene) {
                scene.recenter();
                support.think(power, null);
                helper.assertTrue(initial == 4 + heal, id + " did not cast the initial heal");
                helper.assertTrue(correctShield,
                        id + " granted an incorrect combat or out-of-combat absorption effect");
                assertCost(helper, power, spent, costAtThousand);
                helper.assertTrue(before[0] == 4 && scene.owner.getHealth() == 4 + heal,
                        id + " did not reopen exactly at tick " + ticks);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 80)
    public static void dualStandWaitsForAnEligibleTargetAndHoldsForThreeSeconds(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.healer(PEARL);
        StandPower cream = extra(helper, healer, CREAM);
        StandPower power = StandPower.get(healer);
        helper.assertTrue(StandSlots.summon(healer, 1) && cream.isSummoned(), "Fixture did not summon Cream Starter");
        FriendlyStandSupport support = new FriendlyStandSupport(healer);
        support.think(power, null);
        helper.assertTrue(power.getStamina() == power.getMaxStamina(), "Dual support spent stamina without a recipient");
        scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
        scene.moveOwner(8);
        scene.owner.setHealth(5);
        support.think(power, null);
        float first = scene.owner.getHealth();
        boolean firstShield = scene.owner.hasEffect(MobEffects.ABSORPTION);
        float[] before = new float[1];
        helper.runAfterDelay(59, () -> {
            scene.recenter();
            scene.owner.setHealth(5);
            support.think(power, null);
            before[0] = scene.owner.getHealth();
        });
        helper.runAfterDelay(60, () -> {
            try (scene) {
                scene.recenter();
                support.think(power, null);
                helper.assertTrue(first == 9 && !firstShield && before[0] == 5 && scene.owner.getHealth() == 9
                                && scene.owner.hasEffect(MobEffects.ABSORPTION),
                        "Dual support failed to hold Pearl Jam for three seconds and switch to ready Cream Starter");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void denyAndHeldDoNotSpendTheNextSupport(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf healer = scene.healer(CREAM);
            scene.owner.setHealth(5);
            StandPowerMobGoal goal = new StandPowerMobGoal(healer);
            MobStandAI.setUse(healer, POLICY, MobStandAI.Use.DENY);
            think(goal);
            helper.assertTrue(scene.owner.getHealth() == 5, "DENY allowed friendly support");
            MobStandAI.setUse(healer, POLICY, MobStandAI.Use.ALLOW);
            MobCreatureAIGameTests.refuseSummons(healer, true, false);
            try {
                helper.assertTrue(MobStandAI.think(healer) == MobStandAI.Think.HELD, "Fixture did not hold Stand use");
                for (int tick = 0; tick < 19; tick++) {
                    goal.tick();
                }
                helper.assertTrue(scene.owner.getHealth() == 5, "HELD allowed friendly support");
            }
            finally {
                MobCreatureAIGameTests.refuseSummons(healer, false, false);
            }
            goal.tick();
            helper.assertTrue(scene.owner.getHealth() == 5, "HELD advanced the next support think");
            for (int tick = 1; tick < 20; tick++) {
                goal.tick();
            }
            helper.assertTrue(scene.owner.getHealth() == 11, "The first permitted think did not heal after DENY and HELD");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void wildPearlJamStillServesOnlyItsOwnKind(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf wild = scene.mob(EntityType.WOLF, 0);
            Wolf kin = scene.mob(EntityType.WOLF, 1.0);
            Mob cow = scene.mob(EntityType.COW, 1.5);
            kin.setHealth(2);
            cow.setHealth(2);
            give(wild, PEARL);
            think(wild);
            helper.assertTrue(kin.getHealth() == 6 && cow.getHealth() == 2,
                    "Wild Pearl Jam did not preserve its same-species-only meal");
            Wolf bonded = scene.healer(PEARL);
            scene.owner.setHealth(5);
            think(bonded);
            helper.assertTrue(kin.getHealth() == 6 && scene.owner.getHealth() == 9,
                    "Bonded Pearl Jam still fed the wild kin instead of its owner");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void hostileTargetingABondedAllyCountsOnlyWithinTenBlocks(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf ally = scene.pet(3);
            Mob hostile = scene.mob(EntityType.HUSK, 10);
            hostile.setTarget(ally);
            Wolf pearl = scene.healer(PEARL);
            scene.owner.setHealth(12);
            new FriendlyStandSupport(pearl).think(StandPower.get(pearl), null);
            helper.assertTrue(scene.owner.getHealth() == 12,
                    "A hostile targeting a bonded ally at ten blocks did not prevent non-emergency Pearl Jam support");

            hostile.setPos(scene.center.add(10.01, 0, 0));
            new FriendlyStandSupport(pearl).think(StandPower.get(pearl), null);
            helper.assertTrue(scene.owner.getHealth() == 16,
                    "A hostile beyond ten blocks prevented ordinary Pearl Jam support");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void creamPreShieldsOnlyAnImminentThreatAtHighStamina(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf cream = scene.healer(CREAM);
            StandPower power = StandPower.get(cream);
            FriendlyStandSupport support = new FriendlyStandSupport(cream);
            scene.moveOwner(0);
            Creeper creeper = scene.mob(EntityType.CREEPER, 6.01);
            creeper.setTarget(scene.owner);
            support.think(power, null);
            helper.assertTrue(!scene.owner.hasEffect(MobEffects.ABSORPTION), "An unlit creeper provoked a pre-shield");
            creeper.ignite();
            creeper.setSwellDir(1);
            support.think(power, null);
            helper.assertTrue(!scene.owner.hasEffect(MobEffects.ABSORPTION), "A pre-shield exceeded six blocks");
            creeper.setPos(scene.center.add(6, 0, 0));
            power.setStamina(power.getMaxStamina() * 0.60F);
            support.think(power, null);
            helper.assertTrue(!scene.owner.hasEffect(MobEffects.ABSORPTION), "A pre-shield was cast at exactly 60 percent stamina");
            power.setStamina(power.getMaxStamina() * 0.61F);
            support.think(power, null);
            MobEffectInstance shield = scene.owner.getEffect(MobEffects.ABSORPTION);
            helper.assertTrue(shield != null && shield.getAmplifier() == 0 && shield.getDuration() == 200
                            && scene.owner.getAbsorptionAmount() == 4,
                    "An ignited creeper at six blocks did not provoke ten seconds of Absorption I on the healthy owner");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 55)
    public static void creamPreShieldsForChargingRavagersAndBossesTargetingTheOwner(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf cream = scene.healer(CREAM);
            Mob boss = scene.mob(EntityType.ELDER_GUARDIAN, 4);
            FriendlyStandSupport support = new FriendlyStandSupport(cream);
            StandPower power = StandPower.get(cream);
            boss.setTarget(cream);
            support.think(power, null);
            helper.assertTrue(!scene.owner.hasEffect(MobEffects.ABSORPTION), "A boss targeting a different creature provoked an owner pre-shield");
            boss.setTarget(scene.owner);
            support.think(power, null);
            helper.assertTrue(scene.owner.hasEffect(MobEffects.ABSORPTION), "A nearby boss targeting the owner did not provoke pre-shielding");
        }

        Scene scene = new Scene(helper);
        Wolf cream = scene.activeHealer(CREAM);
        scene.moveOwner(6.5);
        scene.layFloor();
        Ravager ravager = scene.mob(EntityType.RAVAGER, 10.75);
        ravager.setNoAi(false);
        ravager.setNoGravity(false);
        ravager.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 4));
        ravager.setTarget(scene.owner);
        boolean[] approached = new boolean[1];
        boolean[] attacked = new boolean[1];
        boolean[] preShielded = new boolean[1];
        helper.assertTrue(ravager.distanceTo(cream) > 6 && ravager.distanceTo(scene.owner) < 6
                        && ravager.getAttackTick() == 0,
                "Fixture should start with an idle Ravager in the owner's circle only");
        helper.onEachTick(() -> {
            Vec3 towardOwner = scene.owner.position().subtract(ravager.position());
            boolean approaching = ravager.getDeltaMovement().multiply(1, 0, 1).dot(towardOwner) > 0.001D;
            approached[0] |= approaching;
            attacked[0] |= ravager.getAttackTick() > 0 || scene.owner.getHealth() < scene.owner.getMaxHealth();
            preShielded[0] |= approaching && !attacked[0] && ravager.distanceTo(cream) > 6
                    && ravager.distanceTo(scene.owner) <= 6 && scene.owner.hasEffect(MobEffects.ABSORPTION);
        });
        helper.runAfterDelay(44, () -> {
            try (scene) {
                helper.assertTrue(approached[0], "Fixture Ravager never naturally approached its target");
                helper.assertTrue(preShielded[0],
                        "Cream Starter did not shield its owner before the approaching Ravager attacked inside the owner's circle");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void ordinarySupportWaitsForSleepMenusAndEatingButEmergencyBreaksSilence(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf cream = scene.healer(CREAM);
            StandPower power = StandPower.get(cream);
            FriendlyStandSupport support = new FriendlyStandSupport(cream);
            scene.owner.setHealth(18);
            support.think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 18 && power.getStamina() == power.getMaxStamina(),
                    "Ordinary support spent stamina on an untroubled owner at exactly 90 percent");

            scene.owner.setHealth(12);
            scene.owner.setSleepingPos(BlockPos.containing(scene.owner.position()));
            support.think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 12, "Non-emergency support interrupted a sleeping owner");
            scene.owner.clearSleepingPos();

            scene.owner.containerMenu = ChestMenu.oneRow(1, scene.owner.getInventory());
            support.think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 12, "Non-emergency support interrupted an open chest menu");
            scene.owner.containerMenu = scene.owner.inventoryMenu;

            scene.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
            scene.owner.startUsingItem(InteractionHand.MAIN_HAND);
            helper.assertTrue(scene.owner.isUsingItem(), "Fixture did not start eating");
            support.think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 12, "Non-emergency support interrupted an owner who was eating");
            scene.owner.setHealth(7);
            support.think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 13, "An emergency owner was blocked by interaction silence");
            scene.owner.stopUsingItem();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void savingTierBlocksNonurgentAlliesAndChoosesCheaperStand(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf cream = scene.healer(CREAM);
            Wolf ally = scene.pet(2);
            scene.owner.setHealth(17);
            ally.setHealth(15);
            StandPower power = StandPower.get(cream);
            FriendlyStandSupport support = new FriendlyStandSupport(cream);
            power.setStamina(power.getMaxStamina() * 0.50F);
            support.think(power, null);
            helper.assertTrue(ally.getHealth() == 15, "An ordinary ally was treated at exactly 50 percent stamina");

            power.setStamina(power.getMaxStamina() * 0.51F);
            support.think(power, null);
            helper.assertTrue(ally.getHealth() == 21, "An ordinary ally was skipped above 50 percent stamina");

            Wolf pearl = scene.healer(PEARL);
            StandPower pearlPower = StandPower.get(pearl);
            StandPower cheaper = extra(helper, pearl, CREAM);
            pearlPower.setStamina(pearlPower.getMaxStamina() * 0.40F);
            cheaper.setStamina(cheaper.getMaxStamina() * 0.40F);
            float cheaperBefore = cheaper.getStamina();
            scene.owner.setHealth(7);
            new FriendlyStandSupport(pearl).think(pearlPower, null);
            helper.assertTrue(scene.owner.getHealth() == 13 && atStaminaRatio(pearlPower, 0.40F),
                    "Saving tier did not choose the cheaper Cream Starter patch over Pearl Jam's fallback");
            assertCost(helper, cheaper, cheaperBefore - cheaper.getStamina(), 75);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 125)
    public static void staminaCostsAndQuarterThresholdUseTheModifiedMaximum(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf cream = scene.activeHealer(CREAM);
        StandPower power = StandPower.get(cream);
        float ordinaryMax = power.getMaxStamina();
        cream.getPersistentData().putBoolean(TEST_STAMINA, true);
        helper.assertTrue(power.getMaxStamina() == ordinaryMax * TEST_STAMINA_FACTOR && power.getMaxStamina() != 1000,
                "Fixture did not reduce Cream Starter's actual maximum stamina");
        Mob enemy = scene.opponent(cream);
        helper.onEachTick(() -> {
            scene.recenter();
            enemy.setPos(scene.center.add(3, 0, 0));
            enemy.setTarget(scene.owner);
        });
        helper.assertTrue(StandSlots.summon(cream, 0), "Fixture did not summon Cream Starter");
        power.setStamina(power.getMaxStamina() * 0.24F);
        boolean[] observed = new boolean[4];

        helper.runAfterDelay(24, () -> {
            observed[0] = power.isSummoned() && atStaminaRatio(power, 0.24F);
            power.setStamina(power.getMaxStamina() * 0.04F);
        });
        helper.runAfterDelay(44, () -> {
            observed[1] = !power.isSummoned();
            scene.owner.setHealth(12);
            power.setStamina(power.getMaxStamina() * 0.25F);
        });
        helper.runAfterDelay(64, () -> {
            observed[2] = scene.owner.getHealth() == 12 && atStaminaRatio(power, 0.25F);
            power.setStamina(power.getMaxStamina() * 0.35F);
        });
        helper.runAfterDelay(84, () -> {
            observed[3] = scene.owner.getHealth() == 12 && atStaminaRatio(power, 0.35F);
            power.setStamina(power.getMaxStamina() * 0.36F);
        });
        helper.runAfterDelay(104, () -> {
            try (scene) {
                helper.assertTrue(observed[0], "A support Stand recalled despite enough scaled stamina for an emergency");
                helper.assertTrue(observed[1], "An exhausted Stand stayed out while nobody needed treatment");
                helper.assertTrue(observed[2] && observed[3],
                        "An exhausted Stand treated an ordinary injury at 25 or exactly 35 percent");
                helper.assertTrue(scene.owner.getHealth() == 16 && power.isSummoned(),
                        "Ordinary combat support did not return after recovering above 35 percent (owner health "
                                + scene.owner.getHealth() + ", stamina " + power.getStaminaRatio()
                                + ", summoned " + power.isSummoned() + ")");
                assertCost(helper, power, power.getMaxStamina() * 0.36F - power.getStamina(), 90);
                helper.assertTrue(power.getStaminaRatio() >= 0.20F,
                        "The recovered Stand spent below the ordinary support reserve");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void emergencyReserveKeepsStandOutWhileRoutineSupportCannotAffordTheFloor(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf cream = scene.activeHealer(CREAM);
        StandPower power = StandPower.get(cream);
        scene.opponent(cream);
        scene.owner.setHealth(12);
        helper.assertTrue(StandSlots.summon(cream, 0), "Fixture did not summon Cream Starter");
        power.setStamina(power.getMaxStamina() * 0.26F);
        helper.runAfterDelay(24, () -> {
            try (scene) {
                helper.assertTrue(scene.owner.getHealth() == 12 && atStaminaRatio(power, 0.26F),
                        "Routine support spent stamina that would cross the 20 percent reserve");
                helper.assertTrue(power.isSummoned(), "Cream Starter recalled even though it could afford emergency support");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 270)
    public static void depletedStandCanSpendOnlyOnePayableEmergencyBeforeRecovery(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf cream = scene.healer(CREAM);
        StandPower power = StandPower.get(cream);
        FriendlyStandSupport support = new FriendlyStandSupport(cream);
        scene.owner.setHealth(7);
        power.setStamina(power.getMaxStamina() * 0.04F);
        support.think(power, null);
        float unavailable = scene.owner.getHealth();
        power.setStamina(power.getMaxStamina() * 0.34F);
        support.think(power, null);
        float emergency = scene.owner.getHealth();
        helper.runAfterDelay(241, () -> {
            try (scene) {
                scene.recenter();
                scene.owner.setHealth(7);
                power.setStamina(power.getMaxStamina() * 0.34F);
                support.think(power, null);
                helper.assertTrue(unavailable == 7 && emergency == 13 && scene.owner.getHealth() == 7,
                        "Exhausted support did not allow exactly one payable emergency before recovering above 35 percent");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 220)
    public static void creamFollowsUpOnceTwoToFourSecondsAfterCombatClears(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf cream = scene.healer(CREAM);
        FriendlyStandSupport support = new FriendlyStandSupport(cream);
        Mob enemy = scene.mob(EntityType.HUSK, 4);
        enemy.setTarget(scene.owner);
        scene.owner.setHealth(17);
        support.think(StandPower.get(cream), null);
        enemy.discard();
        long[] followedAt = {-1};
        int[] treatments = {0};
        String casterKey = "rotp_mwp:support_ready/" + CREAM;
        String recipientKey = "rotp_mwp:support_again/" + CREAM;
        long start = helper.getLevel().getGameTime();
        helper.onEachTick(() -> {
            scene.recenter();
            support.think(StandPower.get(cream), null);
            if (scene.owner.getHealth() == 20) {
                if (followedAt[0] == -1) {
                    followedAt[0] = helper.getLevel().getGameTime() - start;
                }
                treatments[0]++;
                scene.owner.setHealth(17);
                TacticCooldowns.start(cream, casterKey, 0);
                TacticCooldowns.start(scene.owner, recipientKey, 0);
            }
        });
        helper.runAfterDelay(165, () -> {
            try (scene) {
                helper.assertTrue(followedAt[0] >= 120 && followedAt[0] <= 161 && treatments[0] == 1
                                && !scene.owner.hasEffect(MobEffects.ABSORPTION),
                        "Cream Starter did not follow up with an ordinary patch 2 to 4 seconds after clearance");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 175)
    public static void aMovingOwnerReceivesGoldExperienceInsteadOfACreamPatchAfterCombat(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf cream = scene.healer(CREAM);
        extra(helper, cream, GOLD);
        FriendlyStandSupport support = new FriendlyStandSupport(cream);
        Mob enemy = scene.mob(EntityType.HUSK, 4);
        enemy.setTarget(scene.owner);
        scene.owner.setHealth(17);
        support.think(StandPower.get(cream), null);
        enemy.discard();
        helper.onEachTick(() -> {
            scene.recenter();
            scene.moveOwner(helper.getLevel().getGameTime() % 2 == 0 ? 2 : 2.3);
            support.think(StandPower.get(cream), null);
        });
        helper.runAfterDelay(165, () -> {
            try (scene) {
                helper.assertTrue(scene.owner.hasEffect(MobEffects.REGENERATION) && !scene.owner.hasEffect(MobEffects.ABSORPTION),
                        "Post-combat support did not favor Gold Experience for a moving owner");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void goldExperienceInterceptsCombatPoisonAndHalvesOneEffect(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf gold = scene.healer(GOLD);
            StandPower power = StandPower.get(gold);
            FriendlyStandSupport support = new FriendlyStandSupport(gold);
            scene.mob(EntityType.HUSK, 5).setTarget(scene.owner);
            scene.owner.setHealth(17);
            scene.owner.addEffect(new MobEffectInstance(MobEffects.POISON, 201));
            scene.owner.addEffect(new MobEffectInstance(MobEffects.WITHER, 222));
            scene.moveOwner(6);
            support.think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 17, "Gold Experience pre-treated damage at exactly 85 percent");
            scene.owner.setHealth(16.5F);
            scene.moveOwner(6.01);
            support.think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 16.5F, "Gold Experience exceeded its six-block support range");
            scene.moveOwner(6);
            support.think(power, null);
            MobEffectInstance regeneration = scene.owner.getEffect(MobEffects.REGENERATION);
            int poison = scene.owner.getEffect(MobEffects.POISON).getDuration();
            int wither = scene.owner.getEffect(MobEffects.WITHER).getDuration();
            helper.assertTrue(scene.owner.getHealth() == 19.5F && regeneration != null && regeneration.getDuration() == 48,
                    "Gold Experience did not give three immediate health and six seconds of combat regeneration below 85 percent");
            helper.assertTrue(poison == 100 && wither == 222 || poison == 201 && wither == 111,
                    "Gold Experience did not halve the remaining duration of exactly one poison or wither effect");
            assertCost(helper, power, power.getMaxStamina() - power.getStamina(), 170);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void goldExperienceAlsoInterceptsCombatFire(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf gold = scene.healer(GOLD);
            scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
            scene.owner.setRemainingFireTicks(100);
            scene.owner.setHealth(16.5F);
            new FriendlyStandSupport(gold).think(StandPower.get(gold), null);
            helper.assertTrue(scene.owner.getHealth() == 19.5F && scene.owner.hasEffect(MobEffects.REGENERATION),
                    "Gold Experience did not intercept a burning owner below 85 percent in combat");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 455)
    public static void goldExperienceUsesRealRegenerationAndOutOfCombatCooldownForSelf(GameTestHelper helper) {
        goldSelfRegeneration(helper, false, 156, 200, 400, 2, 14, 110);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 355)
    public static void goldExperienceUsesRealRegenerationAndCombatCooldownForSelf(GameTestHelper helper) {
        goldSelfRegeneration(helper, true, 48, 120, 320, 3, 6, 130);
    }

    private static void goldSelfRegeneration(GameTestHelper helper, boolean combat, int regenerationTicks,
            int totalTicks, int cooldown, int immediate, int pulses, int costAtThousand) {
        Scene scene = new Scene(helper);
        Wolf gold = scene.healer(GOLD);
        StandPower power = StandPower.get(gold);
        FriendlyStandSupport support = new FriendlyStandSupport(gold);
        gold.setInvulnerable(true);
        scene.owner.setInvulnerable(true);
        if (combat) {
            scene.mob(EntityType.HUSK, 5).setTarget(scene.owner);
        }
        scene.owner.setHealth(17);
        gold.setHealth(5);
        support.think(power, null);
        float initial = gold.getHealth();
        MobEffectInstance effect = gold.getEffect(MobEffects.REGENERATION);
        int firstEffectDuration = effect == null ? -1 : effect.getDuration();
        float spent = power.getMaxStamina() - power.getStamina();
        float[] observations = new float[2];
        boolean[] durations = new boolean[2];
        helper.runAfterDelay(totalTicks - 2, () -> durations[0] = gold.hasEffect(MobEffects.REGENERATION));
        helper.runAfterDelay(totalTicks + 2, () -> {
            observations[0] = gold.getHealth();
            durations[1] = !gold.hasEffect(MobEffects.REGENERATION);
        });
        helper.runAfterDelay(cooldown - 1, () -> {
            scene.recenter();
            gold.setHealth(5);
            power.setStamina(power.getMaxStamina());
            support.think(power, null);
            observations[1] = gold.getHealth();
        });
        helper.runAfterDelay(cooldown, () -> {
            try (scene) {
                support.think(power, null);
                helper.assertTrue(initial == 5 + immediate && firstEffectDuration == regenerationTicks
                                && observations[0] == 5 + immediate + pulses && durations[0] && durations[1],
                        "Gold Experience self-care did not give " + immediate + " immediate health and " + pulses + " vanilla regeneration pulses"
                                + " (initial health: " + initial + ", first effect: " + firstEffectDuration
                                + ", final health: " + observations[0] + ", active before end: " + durations[0]
                                + ", cleared after end: " + durations[1] + ")");
                assertCost(helper, power, spent, costAtThousand);
                helper.assertTrue(observations[1] == 5 && gold.getHealth() == 5 + immediate,
                        "Gold Experience self-care did not reopen exactly after " + cooldown + " ticks");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void dualStandSwitchesForRangeAndSpecializedCleanse(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf gold = scene.healer(GOLD);
            extra(helper, gold, CREAM);
            StandPower power = StandPower.get(gold);
            boolean summoned = StandSlots.summon(gold, 0);
            helper.assertTrue(summoned && power.isSummoned(), "Fixture did not summon Gold Experience");
            scene.mob(EntityType.HUSK, 6).setTarget(scene.owner);
            scene.owner.setHealth(12);
            scene.moveOwner(7);
            new FriendlyStandSupport(gold).think(power, null);
            helper.assertTrue(scene.owner.getHealth() == 16 && scene.owner.hasEffect(MobEffects.ABSORPTION),
                    "Dual support did not switch to the Stand that could reach the owner");
        }
        try (Scene scene = new Scene(helper)) {
            Wolf cream = scene.healer(CREAM);
            extra(helper, cream, GOLD);
            StandPower power = StandPower.get(cream);
            boolean summoned = StandSlots.summon(cream, 0);
            helper.assertTrue(summoned && power.isSummoned(), "Fixture did not summon Cream Starter");
            scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
            scene.owner.setHealth(14);
            scene.owner.addEffect(new MobEffectInstance(MobEffects.WITHER, 200));
            new FriendlyStandSupport(cream).think(power, null);
            MobEffectInstance wither = scene.owner.getEffect(MobEffects.WITHER);
            helper.assertTrue(scene.owner.getHealth() == 17 && scene.owner.hasEffect(MobEffects.REGENERATION)
                            && wither != null && wither.getDuration() == 100,
                    "Dual support did not switch from manifested Cream Starter to Gold Experience for wither suppression");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void dualStandKeepsTheManifestedStandForAnOrdinaryCombatWound(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf cream = scene.healer(CREAM);
            StandPower gold = extra(helper, cream, GOLD);
            boolean summoned = StandSlots.summon(cream, 1);
            helper.assertTrue(summoned && gold.isSummoned(), "Fixture did not manifest the secondary Gold Experience");
            scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
            scene.owner.setHealth(12);
            new FriendlyStandSupport(cream).think(StandPower.get(cream), null);
            helper.assertTrue(scene.owner.getHealth() == 15 && scene.owner.hasEffect(MobEffects.REGENERATION)
                            && !scene.owner.hasEffect(MobEffects.ABSORPTION),
                    "Ordinary combat support switched away from an eligible manifested Stand");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 165)
    public static void crazyDiamondGetsThePostCombatTurnForALargeWound(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf cream = scene.healer(CREAM);
        StandPower diamond = extra(helper, cream, DIAMOND);
        StandPower primary = StandPower.get(cream);
        FriendlyStandSupport support = new FriendlyStandSupport(cream);
        Mob enemy = scene.mob(EntityType.HUSK, 4);
        enemy.setTarget(scene.owner);
        support.think(primary, null);
        enemy.discard();
        helper.onEachTick(() -> {
            scene.recenter();
            support.think(primary, null);
        });
        helper.runAfterDelay(105, () -> scene.owner.setHealth(10));
        helper.runAfterDelay(148, () -> {
            try (scene) {
                helper.assertTrue(diamond.getStamina() < diamond.getMaxStamina() && primary.getStamina() == primary.getMaxStamina(),
                        "Post-combat support did not favor Crazy Diamond for a large wound within five blocks");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void dualStandSwitchesToHealItsOwnUser(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf diamond = scene.healer(DIAMOND);
            StandPower gold = extra(helper, diamond, GOLD);
            helper.assertTrue(StandSlots.summon(diamond, 0), "Fixture did not summon Crazy Diamond");
            scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
            scene.owner.setHealth(17);
            diamond.setHealth(5);
            new FriendlyStandSupport(diamond).think(StandPower.get(diamond), null);
            helper.assertTrue(diamond.getHealth() == 8 && diamond.hasEffect(MobEffects.REGENERATION) && gold.isSummoned(),
                    "Dual support did not switch from Crazy Diamond to Gold Experience to heal its user");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void manifestedSupportStaysOutWhileAnEnemyTargetsTheOwner(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Wolf cream = scene.healer(CREAM);
            Wolf other = scene.pet(1);
            StandPower gold = extra(helper, cream, GOLD);
            helper.assertTrue(StandSlots.summon(cream, 1), "Fixture did not manifest Gold Experience");
            Mob enemy = scene.mob(EntityType.HUSK, 4);
            enemy.setTarget(other);
            cream.setTarget(enemy);
            StandPowerMobGoal goal = new StandPowerMobGoal(cream);
            think(goal);
            cream.setTarget(null);
            think(goal);
            helper.assertTrue(gold.isSummoned(), "The support Stand was recalled while an enemy still targeted the owner's side");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 685)
    public static void hungryOwnerGetsOneDishFirstAfterCombatThenWaitsForTheCookingCooldown(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf cream = scene.healer(CREAM);
        cream.setHealth(cream.getMaxHealth());
        cream.setInvulnerable(true);
        scene.owner.setInvulnerable(true);
        StandPower pearl = extra(helper, cream, PEARL);
        StandPower primary = StandPower.get(cream);
        var backpack = new ItemStackHandler(1);
        backpack.setStackInSlot(0, new ItemStack(Items.COOKED_BEEF, 3));
        TEST_INVENTORIES.put(cream, backpack);
        var dish = BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                ResourceLocation.fromNamespaceAndPath("rotp_pj", "pearl_jam_dish"));
        helper.assertTrue(dish != null, "Fixture could not find the Pearl Jam dish component");

        FriendlyStandSupport support = new FriendlyStandSupport(cream);
        Mob enemy = scene.mob(EntityType.HUSK, 4);
        enemy.setTarget(scene.owner);
        scene.owner.setHealth(17);
        support.think(primary, null);
        enemy.discard();
        long start = helper.getLevel().getGameTime();
        long[] delivered = { -1 };
        float[] spent = new float[1];
        helper.onEachTick(() -> {
            scene.recenter();
            long time = helper.getLevel().getGameTime() - start;
            float stamina = pearl.getStamina();
            if (delivered[0] < 0) {
                support.think(primary, null);
                if (scene.owner.getInventory().getItem(0).has(dish)) {
                    delivered[0] = time;
                    spent[0] += stamina - pearl.getStamina();
                }
            }
            else if (time == delivered[0] + 499) {
                ItemStack savedDish = scene.owner.getInventory().removeItemNoUpdate(0);
                support.think(primary, null);
                helper.assertTrue(scene.owner.getInventory().getItem(0).isEmpty(),
                        "Pearl Jam cooked again one tick before its 25-second cooldown");
                scene.owner.getInventory().setItem(0, savedDish);
            }
            else if (time == delivered[0] + 500) {
                support.think(primary, null);
                helper.assertTrue(backpack.getStackInSlot(0).getCount() == 2,
                        "Pearl Jam repeated a dish the owner was already carrying");
                scene.owner.getInventory().removeItemNoUpdate(0);
                support.think(primary, null);
                spent[0] += stamina - pearl.getStamina();
            }
        });
        helper.runAfterDelay(665, () -> {
            try (scene) {
                TEST_INVENTORIES.remove(cream);
                helper.assertTrue(delivered[0] >= 120 && delivered[0] <= 161 && scene.owner.getHealth() == 17
                                && primary.getStamina() == primary.getMaxStamina(),
                        "Post-combat support did not favor cooking for a hungry owner in the follow-up window"
                                + " (first dish tick: " + delivered[0] + ", owner health: " + scene.owner.getHealth()
                                + ", owner food: " + scene.owner.getFoodData().getFoodLevel()
                                + ", Cream Starter stamina: " + primary.getStamina()
                                + "/" + primary.getMaxStamina() + ")");
                helper.assertTrue(scene.owner.getInventory().getItem(0).has(dish) && backpack.getStackInSlot(0).getCount() == 1,
                        "Pearl Jam did not cook again when its cooldown expired and the owner had no dish");
                assertCost(helper, pearl, spent[0], 200);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void interruptedCombatBarrageStillWaitsFourteenSeconds(GameTestHelper helper) {
        interruptedBarrageCooldown(helper, true, 280);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 380)
    public static void interruptedCalmBarrageStillWaitsEighteenSeconds(GameTestHelper helper) {
        interruptedBarrageCooldown(helper, false, 360);
    }

    private static void interruptedBarrageCooldown(GameTestHelper helper, boolean combat, int cooldown) {
        Scene scene = new Scene(helper);
        Wolf diamond = scene.healer(DIAMOND);
        StandPower power = StandPower.get(diamond);
        FriendlyStandSupport support = new FriendlyStandSupport(diamond);
        if (combat) {
            scene.mob(EntityType.HUSK, 4).setTarget(scene.owner);
        }
        scene.owner.setHealth(9);
        support.think(power, null);
        helper.assertTrue(hasSupportBarrage(power), "Crazy Diamond did not start the initial support barrage");
        helper.runAfterDelay(6, () -> scene.moveOwner(6.1));
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(!hasSupportBarrage(power), "Crazy Diamond did not end its out-of-range barrage");
            scene.recenter();
        });
        helper.runAfterDelay(cooldown - 1, () -> {
            scene.recenter();
            scene.owner.setHealth(9);
            power.setStamina(power.getMaxStamina());
            support.think(power, null);
            helper.assertTrue(!hasSupportBarrage(power), "An interrupted Crazy Diamond barrage reopened one tick early");
        });
        helper.runAfterDelay(cooldown, () -> {
            try (scene) {
                support.think(power, null);
                helper.assertTrue(hasSupportBarrage(power), "An interrupted Crazy Diamond barrage did not reopen at " + cooldown + " ticks");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHealthyOwnerDoesNotSilenceAnAllysEmergency(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.activeHealer(GOLD);
        Wolf ally = scene.pet(3);
        ally.setHealth(1);
        helper.runAfterDelay(24, () -> {
            try (scene) {
                helper.assertTrue(scene.owner.getHealth() == scene.owner.getMaxHealth(),
                        "Fixture: the owner should stay healthy through the ally's emergency");
                helper.assertTrue(ally.getHealth() >= 3 && ally.hasEffect(MobEffects.REGENERATION),
                        "Gold Experience did not treat an emergency ally while the owner was healthy");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHealthyOwnerDoesNotSilenceTheHealersOwnWound(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(GOLD);
        healer.setHealth(5);
        helper.runAfterDelay(24, () -> {
            try (scene) {
                helper.assertTrue(scene.owner.getHealth() == scene.owner.getMaxHealth(),
                        "Fixture: the owner should stay healthy through the healer's own injury");
                helper.assertTrue(healer.getHealth() >= 7 && healer.hasEffect(MobEffects.REGENERATION),
                        "Gold Experience did not heal its own user while the owner was healthy");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHungryHealthyOwnerReceivesARealPearlJamDish(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(PEARL);
        var backpack = new ItemStackHandler(1);
        backpack.setStackInSlot(0, new ItemStack(Items.COOKED_BEEF, 2));
        TEST_INVENTORIES.put(healer, backpack);
        var dish = BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                ResourceLocation.fromNamespaceAndPath("rotp_pj", "pearl_jam_dish"));
        helper.runAfterDelay(24, () -> {
            try (scene) {
                helper.assertTrue(dish != null, "Fixture could not find the Pearl Jam dish component");
                helper.assertTrue(scene.owner.getHealth() == scene.owner.getMaxHealth()
                                && scene.owner.getFoodData().getFoodLevel() == 10,
                        "The meal fixture lost health or hunger changed before the owner ate");
                helper.assertTrue(scene.owner.getInventory().getItem(0).has(dish)
                                && backpack.getStackInSlot(0).getCount() == 1,
                        "Pearl Jam did not turn one backpack ingredient into a real dish for the hungry, healthy owner");
                StandEntity pearl = StandPower.get(healer).getSummonedStandEntity();
                helper.assertTrue(pearl != null && pearl.isAddedToLevel(),
                        "Single-slot Pearl Jam did not manifest to cook");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void twentyFourPercentStaminaCanPayAnEmergencyBelowTheReserve(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(CREAM);
        StandPower power = StandPower.get(healer);
        scene.owner.setHealth(5);
        float starting = power.getMaxStamina() * 0.24F;
        power.setStamina(starting);
        helper.runAfterDelay(24, () -> {
            try (scene) {
                helper.assertTrue(scene.owner.getHealth() == 11,
                        "Cream Starter did not treat an emergency at 24 percent stamina");
                assertCost(helper, power, starting - power.getStamina(), 75);
                helper.assertTrue(power.getStaminaRatio() < 0.20F,
                        "The emergency did not use stamina below the ordinary reserve");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void aSingleStandManifestsForSupportAndStaysOutForFiftyTicks(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(CREAM);
        StandPower power = StandPower.get(healer);
        scene.owner.setHealth(12);
        long[] castAt = { -1L };
        StandEntity[] manifestation = new StandEntity[1];
        boolean[] stillOutBeforeRecall = new boolean[1];
        boolean[] recallingAfterLinger = new boolean[1];
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (castAt[0] < 0 && scene.owner.getHealth() == 18) {
                castAt[0] = now;
                manifestation[0] = power.getSummonedStandEntity();
            }
            if (castAt[0] >= 0 && now == castAt[0] + 49) {
                stillOutBeforeRecall[0] = manifestation[0] != null
                        && power.getSummonedStandEntity() == manifestation[0]
                        && (manifestation[0].getCurStandAction() == null
                                || manifestation[0].getCurStandAction().ability != ModSpecialActions.STAND_UNSUMMON.get());
            }
            if (castAt[0] >= 0 && now == castAt[0] + 51) {
                StandEntity stand = power.getSummonedStandEntity();
                recallingAfterLinger[0] = stand == null || stand.getCurStandAction() != null
                        && stand.getCurStandAction().ability == ModSpecialActions.STAND_UNSUMMON.get();
            }
        });
        helper.runAfterDelay(80, () -> {
            try (scene) {
                helper.assertTrue(castAt[0] >= 0 && manifestation[0] != null,
                        "Single-slot Cream Starter healed without summoning its Stand");
                helper.assertTrue(stillOutBeforeRecall[0] && recallingAfterLinger[0],
                        "Cream Starter did not hold the same manifestation until its fifty-tick recall");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 150)
    public static void aCombatStandSwitchesToSupportThenReturnsToAttack(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(STAR);
        StandPower combat = StandPower.get(healer);
        StandPower support = extra(helper, healer, CREAM);
        scene.opponent(healer);
        scene.moveOwner(0.8);
        StandEntity[] initial = new StandEntity[1];
        boolean[] attackedAfterReturning = new boolean[1];

        helper.runAfterDelay(5, () -> {
            initial[0] = combat.getSummonedStandEntity();
            scene.owner.setHealth(5);
        });
        helper.runAfterDelay(24, () -> {
            if (initial[0] == null || initial[0].getEffectiveRange() < healer.distanceTo(scene.owner)
                    || scene.owner.getHealth() != 9 || combat.isSummoned() || !support.isSummoned()) {
                scene.close();
                helper.fail("The manifested combat Stand did not switch to Cream Starter for an emergency within its own range");
            }
        });
        helper.runAfterDelay(64, () -> {
            if (combat.isSummoned() || !support.isSummoned()) {
                scene.close();
                helper.fail("The combat Stand returned during the three-second support switch lock");
            }
        });
        helper.onEachTick(() -> {
            StandEntity stand = combat.getSummonedStandEntity();
            attackedAfterReturning[0] |= stand != initial[0] && !support.isSummoned() && combatAction(stand);
        });
        helper.runAfterDelay(140, () -> {
            try (scene) {
                helper.assertTrue(combat.isSummoned() && !support.isSummoned() && attackedAfterReturning[0],
                        "The combat Stand did not return and attack after the support switch lock");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 125)
    public static void anIdleSecondarySupportStandGivesCombatBackToThePrimary(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(STAR);
        StandPower combat = StandPower.get(healer);
        StandPower support = extra(helper, healer, CREAM);
        scene.opponent(healer);
        scene.owner.setHealth(12);
        helper.assertTrue(StandSlots.summon(healer, 1) && support.isSummoned(),
                "Fixture could not start with the secondary support Stand manifested");
        boolean[] attacked = new boolean[1];
        boolean[] patched = new boolean[1];
        helper.runAfterDelay(24, () -> patched[0] = support.isSummoned() && scene.owner.getHealth() == 16
                && scene.owner.hasEffect(MobEffects.ABSORPTION));
        helper.onEachTick(() -> attacked[0] |= combatAction(combat.getSummonedStandEntity()));
        helper.runAfterDelay(115, () -> {
            try (scene) {
                helper.assertTrue(patched[0], "Fixture Cream Starter did not land the ordinary combat patch");
                helper.assertTrue(combat.isSummoned() && !support.isSummoned() && attacked[0],
                        "A secondary support Stand with no recipient blocked the primary from resuming attacks"
                                + " (combat out: " + combat.isSummoned() + ", support out: " + support.isSummoned()
                                + ", attack observed: " + attacked[0] + ")");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void activePearlJamYieldsToCreamStarterForAnOrdinaryCombatWound(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(PEARL);
        StandPower pearl = StandPower.get(healer);
        StandPower cream = extra(helper, healer, CREAM);
        scene.opponent(healer);
        scene.owner.setHealth(12);
        helper.assertTrue(StandSlots.summon(healer, 0) && pearl.isSummoned(),
                "Fixture could not manifest Pearl Jam before the combat think");
        helper.runAfterDelay(24, () -> {
            try (scene) {
                helper.assertTrue(scene.owner.getHealth() == 16 && scene.owner.hasEffect(MobEffects.ABSORPTION)
                                && cream.isSummoned() && !pearl.isSummoned(),
                        "Active Pearl Jam blocked Cream Starter despite having no legal treatment for the combat wound");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 125)
    public static void mainPearlJamDoesNotClaimASecondaryCombatStandPick(GameTestHelper helper) {
        pearlWithSecondaryCombat(helper, STAR);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 125)
    public static void secondaryGoldExperienceCanAttackWhenThereIsNoSupportNeed(GameTestHelper helper) {
        pearlWithSecondaryCombat(helper, GOLD);
    }

    private static void pearlWithSecondaryCombat(GameTestHelper helper, ResourceLocation secondaryId) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(PEARL);
        StandPower secondary = extra(helper, healer, secondaryId);
        secondary.setResolveLevel(4);
        scene.opponent(healer);
        healer.setHealth(healer.getMaxHealth() - 5);
        healer.setInvulnerable(true);
        boolean[] attacked = new boolean[1];
        helper.onEachTick(() -> attacked[0] |= combatAction(secondary.getSummonedStandEntity()));
        helper.runAfterDelay(115, () -> {
            try (scene) {
                helper.assertTrue(attacked[0],
                        "Primary Pearl Jam intercepted the secondary combat pick for " + secondaryId);
                helper.assertTrue(TacticCooldowns.ready(healer, PearlJamMobTactic.COOLDOWN),
                        "Bonded Pearl Jam fell back to its old same-species tactic without a support recipient");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void deniedGoalRecallsBothStandsBeforeReadingTheTargetSupplier(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(CREAM);
        StandPower first = StandPower.get(healer);
        StandPower second = extra(helper, healer, PEARL);
        Mob enemy = scene.opponent(healer);
        int[] targetReads = new int[1];
        MobStandAI.setTargetSupplier(healer, POLICY, mob -> {
            targetReads[0]++;
            return enemy;
        });
        helper.assertTrue(StandSlots.summon(healer, 0) && StandSlots.summon(healer, 1),
                "Fixture could not manifest both Stands before DENY");
        scene.owner.setHealth(5);
        MobStandAI.setUse(healer, POLICY, MobStandAI.Use.DENY);
        helper.runAfterDelay(24, () -> {
            try (scene) {
                helper.assertTrue(targetReads[0] == 0, "DENY read the combat target supplier " + targetReads[0] + " times");
                helper.assertTrue(!first.isSummoned() && !second.isSummoned() && scene.owner.getHealth() == 5,
                        "DENY did not put both Stands away without treating the emergency");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 65)
    public static void timeEraseReservationAlsoDefersFriendlySupport(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf healer = scene.activeHealer(KING);
        StandPower king = StandPower.get(healer);
        king.setResolveLevel(4);
        StandPower gold = extra(helper, healer, GOLD);
        Mob enemy = scene.opponent(healer);
        ServerPlayer player = scene.player(6, GameType.SURVIVAL, false);
        scene.owner.setHealth(12);
        scene.owner.addEffect(new MobEffectInstance(MobEffects.POISON, 400));
        // Fail each chance-based first Erase roll while the goal reserves its ready key.
        long failedFirstRoll = 2048L;
        helper.assertTrue(RandomSource.create(failedFirstRoll).nextFloat() >= 0.8F,
                "Fixture seed would start Time Erase immediately");
        MobStandAI.setTargetSupplier(healer, POLICY, mob -> {
            mob.getRandom().setSeed(failedFirstRoll);
            return player;
        });
        helper.runAfterDelay(24, () -> {
            boolean regeneration = scene.owner.hasEffect(MobEffects.REGENERATION);
            boolean kingOut = king.isSummoned();
            if (!kingOut || regeneration) {
                scene.close();
                helper.fail("Gold Experience interrupted King Crimson's first Time Erase reservation"
                        + " (King Crimson out: " + kingOut + ", owner regeneration: " + regeneration + ")");
            }
            var erase = MobPowerUtil.timeErase(king);
            if (erase == null || king.updateAvailableMoves().inMovesetAndCanBeUsed.get(erase.name()) != erase) {
                scene.close();
                helper.fail("Fixture King Crimson did not have a ready first Time Erase during the reservation");
            }
            MobStandAI.setTargetSupplier(healer, POLICY, mob -> enemy);
        });
        helper.runAfterDelay(47, () -> {
            try (scene) {
                helper.assertTrue(gold.isSummoned() && scene.owner.hasEffect(MobEffects.REGENERATION),
                        "The support think did not run when the Time Erase reservation ended");
            }
            helper.succeed();
        });
    }

    private static boolean combatAction(StandEntity stand) {
        return stand != null && stand.getCurStandAction() != null
                && !stand.getCurStandAction().isOver()
                && stand.getCurStandAction().ability instanceof StandEntityAbility;
    }

    private static boolean hasSupportBarrage(StandPower power) {
        var stand = power.getSummonedStandEntity();
        if (stand == null) {
            return false;
        }
        var action = stand.getCurStandAction();
        return action != null && !action.isOver() && action.getEntityAnim() == ActionAnimIdentifier.getOrCreate("barrage", false);
    }

    private static boolean atStaminaRatio(StandPower power, float ratio) {
        return Math.abs(power.getStamina() - power.getMaxStamina() * ratio) < 0.01F;
    }

    private static void assertCost(GameTestHelper helper, StandPower power, float spent, int costAtThousand) {
        float expected = costAtThousand * power.getMaxStamina() / 1000.0F;
        helper.assertTrue(Math.abs(spent - expected) < 0.01F,
                "Support paid " + spent + " stamina instead of the scaled cost " + expected);
    }

    private static StandPower extra(GameTestHelper helper, Wolf healer, ResourceLocation id) {
        helper.assertTrue(StandSlots.enable(healer, POLICY, 1), "Fixture could not enable the extra Stand slot");
        StandPower power = StandSlots.power(healer, 1);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand(id))).applied(),
                "Fixture could not insert " + id);
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static StandType stand(ResourceLocation id) {
        return JojoRegistries.DEFAULT_STANDS_REG.get(id);
    }

    private static void give(Mob mob, ResourceLocation id) {
        if (!MobStandPoolGameTests.grantForTest(mob, stand(id))) {
            throw new IllegalStateException("Fixture could not give " + id);
        }
        StandPower power = StandPower.get(mob);
        power.setStamina(power.getMaxStamina());
    }

    private static void think(Mob mob) {
        think(new StandPowerMobGoal(mob));
    }

    private static void think(StandPowerMobGoal goal) {
        for (int tick = 0; tick < 20; tick++) {
            goal.tick();
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerPlayer owner;
        final Vec3 center;
        final String team;
        final List<Mob> mobs = new ArrayList<>();
        final Map<BlockPos, BlockState> floor = new HashMap<>();
        final List<ServerPlayer> players = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 15.0, 0.5, 5.0);
            team = "aid-" + UUID.randomUUID();
            helper.getLevel().getScoreboard().addPlayerTeam(team).setAllowFriendlyFire(false);
            owner = player(2.0, GameType.SURVIVAL, true);
        }

        ServerPlayer player(double distance, GameType mode, boolean allied) {
            var level = helper.getLevel();
            UUID id = UUID.randomUUID();
            GameProfile profile = new GameProfile(id, "aid-" + id.toString().substring(0, 8));
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(mode);
            player.setNoGravity(true);
            player.getFoodData().setFoodLevel(10);
            player.getFoodData().setSaturation(0);
            player.setPos(center.add(distance, 0, 0));
            if (allied) {
                level.getScoreboard().addPlayerToTeam(player.getScoreboardName(), level.getScoreboard().getPlayerTeam(team));
            }
            players.add(player);
            return player;
        }

        void recenter() {
            owner.setDeltaMovement(Vec3.ZERO);
            moveOwner(2);
            for (Mob mob : mobs) {
                if (mob.isAlive()) {
                    mob.setDeltaMovement(Vec3.ZERO);
                    mob.setPos(center);
                }
            }
        }

        void moveOwner(double distance) {
            owner.setPos(center.add(distance, 0, 0));
        }

        <T extends Mob> T mob(EntityType<T> type, double distance) {
            T mob = type.create(helper.getLevel());
            helper.assertTrue(mob != null, "Missing mob fixture " + type);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.setPos(center.add(distance, 0, 0));
            helper.getLevel().addFreshEntity(mob);
            mobs.add(mob);
            return mob;
        }

        Wolf pet(double distance) {
            Wolf wolf = mob(EntityType.WOLF, distance);
            wolf.tame(owner);
            CreatureBonds.invalidate(wolf);
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, owner.getUUID()), "Fixture wolf lacks its owner bond");
            return wolf;
        }

        Wolf healer(ResourceLocation id) {
            Wolf wolf = pet(0);
            give(wolf, id);
            return wolf;
        }

        Wolf activeHealer(ResourceLocation id) {
            Wolf wolf = healer(id);
            wolf.setNoAi(false);
            wolf.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            wolf.getPersistentData().putBoolean(FREEZE_STAMINA, true);
            helper.assertTrue(helper.getLevel().isPositionEntityTicking(wolf.blockPosition()),
                    "The healer must be in the chunk where the goal can tick");
            return wolf;
        }

        Mob opponent(Wolf healer) {
            Mob enemy = mob(EntityType.HUSK, 3);
            enemy.setInvulnerable(true);
            enemy.setTarget(owner);
            MobStandAI.setTargetSupplier(healer, POLICY, wolf -> enemy);
            return enemy;
        }

        void layFloor() {
            BlockPos low = BlockPos.containing(center.add(-1, -1, -1));
            BlockPos high = BlockPos.containing(center.add(12, -1, 1));
            ServerLevel level = helper.getLevel();
            for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
                floor.put(pos.immutable(), level.getBlockState(pos));
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
        }

        @Override
        public void close() {
            for (Mob mob : mobs) {
                TEST_INVENTORIES.remove(mob);
                MobStandAI.clear(mob, POLICY);
                StandSlots.unsummonAll(mob);
                mob.discard();
            }
            for (ServerPlayer player : players) {
                player.connection.disconnect(Component.literal("Friendly support test complete"));
            }
            floor.forEach(helper.getLevel()::setBlockAndUpdate);
            var scoreboard = helper.getLevel().getScoreboard();
            scoreboard.removePlayerTeam(scoreboard.getPlayerTeam(team));
        }
    }
}
