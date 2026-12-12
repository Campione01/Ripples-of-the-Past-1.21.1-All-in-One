package rotp.addons.stand_bearing_creatures.entity.goal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

/** Creature policies exercised through the live Stand goal. */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobCreatureAIGameTests {
    private static final String BATCH = "mwp_creature_ai";
    private static final ResourceLocation CRAZY_DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "crazy_diamond");
    private static final ResourceLocation SETTER = ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID,
            "creature_ai_test");

    private MobCreatureAIGameTests() {}

    private record Fight(Mob mob, Cow cow, StandPower power, StandPowerMobGoal goal) {}

    private static Fight fight(GameTestHelper helper) {
        var level = helper.getLevel();
        Mob mob = EntityType.HUSK.create(level);
        Cow cow = EntityType.COW.create(level);
        helper.assertTrue(mob != null && cow != null, "Missing mob fixtures");
        Vec3 pos = TemplateChunkLayout.absolute(helper, new Vec3(2.5D, 2.0D, 2.5D), -1.5D, 6.5D, 0.5D, 4.5D);
        mob.moveTo(pos.x, pos.y, pos.z, -90.0F, 0.0F);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        cow.moveTo(pos.x + 2.0D, pos.y, pos.z, 0.0F, 0.0F);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        level.addFreshEntity(mob);
        level.addFreshEntity(cow);
        helper.assertTrue(MobPowerUtil.isEligibleMob(mob) && MobPowerUtil.grantStand(mob, ModStands.CRAZY_DIAMOND.get(), true),
                "Setup: could not give the husk Crazy Diamond.");
        StandPower power = StandPower.get(mob);
        power.setStamina(power.getMaxStamina());
        return new Fight(mob, cow, power, new StandPowerMobGoal(mob));
    }

    private static void end(Fight fight) {
        StandSlots.unsummonAll(fight.mob());
        if (fight.power().isSummoned()) {
            fight.power().getPowerType().forceUnsummon(fight.mob(), fight.power());
        }
        fight.mob().discard();
        fight.cow().discard();
    }

    private static void tick(Fight fight, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            fight.goal().tick();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aDeniedStandAIPutsItsStandsAwayAndReachesNoTactic(GameTestHelper helper) {
        Fight fight = fight(helper);
        List<MobStandTacticContext> thinks = new ArrayList<>();
        MobStandTactic tactic = context -> {
            thinks.add(context);
            return false;
        };
        helper.assertTrue(MobStandTactics.register(CRAZY_DIAMOND, tactic), "Setup: Crazy Diamond already had a tactic");
        try {
            MobStandAI.setUse(fight.mob(), SETTER, MobStandAI.Use.DENY);
            fight.mob().setTarget(fight.cow());
            tick(fight, 1);
            helper.assertTrue(!fight.power().isSummoned(), "DENY allowed the first Stand summon");
            tick(fight, 39);
            helper.assertTrue(fight.goal().thinkHolds(fight.power(), fight.cow()), "DENY did not hold the press think");
            fight.goal().tacticClaims(fight.power(), fight.cow());
            helper.assertTrue(thinks.isEmpty() && fight.goal().picksMade() == 0 && !fight.power().isSummoned(),
                    "Under DENY the Stand AI asked the tactic " + thinks.size() + " times, picked "
                            + fight.goal().picksMade() + " times or left the Stand out: " + fight.power().isSummoned());
            fight.mob().setTarget(null);
            tick(fight, 40);
            helper.assertTrue(thinks.isEmpty(), "Under DENY the tactic thought out of combat " + thinks.size() + " times");
            // the gate, not the fixture: once the DENY is taken back the tactic thinks again
            MobStandAI.setUse(fight.mob(), SETTER, MobStandAI.Use.PASS);
            fight.mob().setTarget(fight.cow());
            tick(fight, 20);
            helper.assertTrue(thinks.size() == 1 && fight.goal().picksMade() == 1,
                    "Without the DENY the think did not reach the tactic and the pick: " + thinks.size() + " asks, "
                            + fight.goal().picksMade() + " picks");
        }
        finally {
            MobStandTactics.unregister(CRAZY_DIAMOND, tactic);
            MobStandAI.clear(fight.mob(), SETTER);
            end(fight);
        }
        helper.succeed();
    }

    // UF4-CG-D08: a creature that cannot use its Stand now (its summon refused, as D4C refuses an unconscious Love Train
    // vessel's; a stun between two of its renewals) has its Stand AI do nothing with it: no summon, press or putting
    // away. A slot Stand whose summon alone is refused stays in while the first comes out.
    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aCreatureThatCannotUseItsStandIsNotMadeToSummonPressOrPutItAway(GameTestHelper helper) {
        Fight fight = fight(helper);
        try {
            refuseSummons(fight.mob(), true, false);
            fight.mob().setTarget(fight.cow());
            tick(fight, 40);
            helper.assertTrue(!fight.power().isSummoned() && fight.goal().picksMade() == 0,
                    "Its Stand AI summoned a Stand its user may not summon, or picked " + fight.goal().picksMade() + " presses");
            refuseSummons(fight.mob(), false, false);
            tick(fight, 1);
            StandEntity stand = fight.power().getSummonedStandEntity();
            helper.assertTrue(stand != null, "Setup: its Stand did not come out once it may");
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            refuseSummons(fight.mob(), true, false);
            int picks = fight.goal().picksMade();
            for (int tick = 0; tick < 40; tick++) {
                fight.goal().tick();
                helper.assertTrue(stand.getCurStandAction() == null && fight.goal().picksMade() == picks,
                        "Its Stand AI pressed a Stand its user cannot use");
            }
            fight.mob().setTarget(null);
            tick(fight, 20);
            helper.assertTrue(fight.power().isSummoned(), "Its Stand AI put away a Stand its user cannot use");
            refuseSummons(fight.mob(), false, true);
            helper.assertTrue(StandSlots.enable(fight.mob(), SETTER, 1), "Setup: no Stand slot for the husk");
            StandPower slot = StandSlots.power(fight.mob(), 1);
            helper.assertTrue(slot != null && StandPowerTransitions.insert(slot,
                    new StandInstance(ModStands.STAR_PLATINUM.get())).status() == StandPowerTransitions.Status.APPLIED,
                    "Setup: could not give the slot Star Platinum");
            fight.mob().setTarget(fight.cow());
            tick(fight, 1);
            helper.assertTrue(fight.power().isSummoned() && !slot.isSummoned(),
                    "Its Stand AI summoned a slot Stand whose summon its user's key would have refused");
        }
        finally {
            refuseSummons(fight.mob(), false, false);
            end(fight);
        }
        helper.succeed();
    }

    private static final Set<UUID> REFUSED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> SLOTS_REFUSED = ConcurrentHashMap.newKeySet();
    private static boolean refusing;

    /** Refuses the summon key of the mob's Stands (or of its slot Stands only), as D4C refuses an unconscious vessel's. */
    public static synchronized void refuseSummons(Mob mob, boolean all, boolean slots) {
        if (!refusing) {
            refusing = true;
            StandSummonCommandBlockers.register(
                    ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID, "gametest_refused_summon"),
                    (user, power, summoning) -> summoning && (REFUSED.contains(user.getUUID())
                            || power.getSlot() > 0 && SLOTS_REFUSED.contains(user.getUUID())));
        }
        UUID id = mob.getUUID();
        if (all) {
            REFUSED.add(id);
        }
        else {
            REFUSED.remove(id);
        }
        if (slots) {
            SLOTS_REFUSED.add(id);
        }
        else {
            SLOTS_REFUSED.remove(id);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aStandOnlyMobIsNeverTurnedAndItsStandsFightTheSuppliedTarget(GameTestHelper helper) {
        Fight fight = fight(helper);
        try {
            MobStandAI.setCombat(fight.mob(), SETTER, MobStandAI.Combat.STAND_ONLY);
            MobStandAI.setTargetSupplier(fight.mob(), SETTER, mob -> fight.cow());
            fight.mob().setYRot(90.0F);
            tick(fight, 1);
            helper.assertTrue(fight.power().isSummoned(), "The Stand did not fight the supplied target");
            helper.assertTrue(fight.goal().lookTarget().getMainEntity() != fight.cow(), "The fixture must look away");
            pressHeavy(helper, fight);
            helper.assertTrue(LivingComponentAction.getAim(fight.mob()).getTarget().getMainEntity() == fight.cow()
                            && fight.power().getSummonedStandEntity().getCurStandAction() != null,
                    "The Stand-only press did not aim at the supplied target");
            helper.assertTrue(fight.mob().getTarget() == null && !fight.mob().getLookControl().isLookingAtTarget(),
                    "The Stand-only goal wrote the native target or turned its mob");
        }
        finally {
            MobStandAI.clear(fight.mob(), SETTER);
            end(fight);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aNormalStandMobTurnsAndPressesAlongItsLook(GameTestHelper helper) {
        Fight fight = fight(helper);
        try {
            MobStandAI.setTargetSupplier(fight.mob(), SETTER, mob -> fight.cow());
            tick(fight, 1);
            helper.assertTrue(fight.power().isSummoned() && fight.mob().getLookControl().isLookingAtTarget(),
                    "A normal Stand goal did not follow the supplied target");
            fight.mob().getLookControl().tick();
            fight.mob().getLookControl().tick();
            fight.mob().setYRot(90.0F);
            fight.mob().setXRot(0.0F);
            ActionTarget expected = fight.goal().lookTarget();
            helper.assertTrue(expected.getMainEntity() != fight.cow() && !fight.mob().getLookControl().isLookingAtTarget(),
                    "The fixture must look away and have no queued turn");
            pressHeavy(helper, fight);
            helper.assertTrue(fight.mob().getLookControl().isLookingAtTarget()
                            && expected.equals(LivingComponentAction.getAim(fight.mob()).getTarget()),
                    "The normal press did not turn the mob and use its current look");
        }
        finally {
            MobStandAI.clear(fight.mob(), SETTER);
            end(fight);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aNormalStandMobAimsPastThreeBlocksUntilAWall(GameTestHelper helper) {
        Fight fight = fight(helper);
        Vec3 eyes = fight.mob().getEyePosition();
        BlockPos wall = BlockPos.containing(eyes.add(3.5D, 0, 0));
        var level = helper.getLevel();
        var oldBlock = level.getBlockState(wall);
        try {
            fight.mob().setYRot(-90.0F);
            fight.mob().setXRot(0.0F);
            fight.cow().setPos(eyes.add(6.0D, -fight.cow().getBbHeight() / 2.0D, 0));
            helper.assertTrue(fight.goal().lookTarget().getMainEntity() == fight.cow(),
                    "The automatic Stand goal cannot aim at a visible target six blocks away");
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            helper.assertTrue(wall.equals(fight.goal().lookTarget().getBlockPos()),
                    "A wall must stop an ordinary Stand skill's aim");
        }
        finally {
            level.setBlockAndUpdate(wall, oldBlock);
            end(fight);
        }
        helper.succeed();
    }

    private static void pressHeavy(GameTestHelper helper, Fight fight) {
        var stand = fight.power().getSummonedStandEntity();
        helper.assertTrue(stand != null, "The fixture must have a summoned Stand");
        stand.summonLockTicks = 0;
        stand.gradualSummonWeaknessTicks = 0;
        Ability heavy = fight.power().getAbility("heavy_punch");
        helper.assertTrue(heavy != null && fight.goal().performNamed(fight.power(), Map.of("heavy_punch", heavy),
                        "heavy_punch", null, fight.cow()), "The fixture could not make the named press");
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aStandSlotsStandComesOutWithTheFirstAndTakesPressesInTurn(GameTestHelper helper) {
        Fight fight = fight(helper);
        try {
            helper.assertTrue(StandSlots.enable(fight.mob(), SETTER, 1), "Setup: no Stand slot for the husk");
            StandPower slot = StandSlots.power(fight.mob(), 1);
            helper.assertTrue(slot != null && StandPowerTransitions.insert(slot,
                    new StandInstance(ModStands.STAR_PLATINUM.get())).status() == StandPowerTransitions.Status.APPLIED,
                    "Setup: could not give the slot Star Platinum");
            slot.setStamina(slot.getMaxStamina());
            fight.mob().setTarget(fight.cow());
            tick(fight, 1);
            helper.assertTrue(fight.power().isSummoned() && slot.isSummoned(),
                    "The slot's Stand did not come out with the first");
            tick(fight, 39);
            helper.assertTrue(fight.goal().slotPresses() >= 1,
                    "The slot's Stand took no press in two thinks: " + fight.goal().slotPresses());
            fight.mob().setTarget(null);
            fight.power().getPowerType().forceUnsummon(fight.mob(), fight.power());
            tick(fight, 1);
            helper.assertTrue(!slot.isSummoned(), "The slot's Stand did not go away with the first");
        }
        finally {
            end(fight);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aBondedCreatureGetsNoExtraHurtByTargetGoal(GameTestHelper helper) {
        var level = helper.getLevel();
        // horses: no hurt-by target goal of their kind's own
        Horse tamed = EntityType.HORSE.create(level);
        Horse wild = EntityType.HORSE.create(level);
        helper.assertTrue(tamed != null && wild != null, "Missing horses");
        Vec3 pos = TemplateChunkLayout.absolute(helper, new Vec3(2.5D, 2.0D, 2.5D), -1.5D, 6.5D, 0.5D, 4.5D);
        tamed.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        wild.moveTo(pos.x + 2.0D, pos.y, pos.z, 0.0F, 0.0F);
        tamed.setTamed(true);
        tamed.setOwnerUUID(UUID.randomUUID());
        try {
            level.addFreshEntity(tamed);
            level.addFreshEntity(wild);
            helper.assertTrue(CreatureBonds.isBonded(tamed) && !CreatureBonds.isBonded(wild), "Setup: bonds");
            helper.assertTrue(MobPowerUtil.isEligibleMob(tamed) && MobPowerUtil.isEligibleMob(wild),
                    "Setup: horses are not eligible");
            helper.assertTrue(!hasHurtBy(tamed) && hasHurtBy(wild),
                    "A bonded creature got Stand-Bearing Creatures' hurt-by target goal, or a wild one did not");
        }
        finally {
            tamed.discard();
            wild.discard();
        }
        helper.succeed();
    }

    private static boolean hasHurtBy(Mob mob) {
        return mob.targetSelector.getAvailableGoals().stream()
                .anyMatch(wrapped -> wrapped.getGoal() instanceof HurtByTargetGoal);
    }
}
