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
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.mechanics.combo.ComboStep;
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

    private static void resize(Mob mob, double factor) {
        mob.getAttribute(Attributes.SCALE).setBaseValue(factor);
        mob.refreshDimensions();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aStandMobScalesItsSearchAndAimOnce(GameTestHelper helper) {
        Fight fight = fight(helper);
        var longRange = MobPowerConfig.LONG_RANGE_STANDS.get();
        try {
            Mob mob = fight.mob();
            MobPowerConfig.LONG_RANGE_STANDS.set(List.of());
            helper.assertTrue(fight.goal().maximumTargetRange(fight.power()) == 12.5D, "Normal target range changed");
            mob.setPos(TemplateChunkLayout.absolute(helper, new Vec3(2.5D, 2.0D, 2.5D), 0, 11, 0, 5));
            resize(mob, 0.25D);
            mob.setTarget(fight.cow());
            fight.cow().setPos(mob.position().add(7.25D, 0, 0));
            tick(fight, 1);
            helper.assertTrue(!fight.power().isSummoned() && fight.goal().lookTarget().getMainEntity() != fight.cow(),
                    "A quarter-size husk searched or aimed past 6.25 blocks");
            fight.cow().setPos(mob.position().add(6.25D, 0, 0));
            tick(fight, 1);
            helper.assertTrue(fight.power().isSummoned() && fight.goal().lookTarget().getMainEntity() == fight.cow(),
                    "A quarter-size husk failed to summon and aim at the search boundary");
            MobPowerConfig.LONG_RANGE_STANDS.set(List.of(CRAZY_DIAMOND.toString()));
            helper.assertTrue(fight.goal().maximumTargetRange(fight.power()) == 16.0D, "Long-range search did not shrink");
            resize(mob, 4.0D);
            helper.assertTrue(fight.goal().maximumTargetRange(fight.power()) == 48.0D, "Long-range search exceeded its cap");
        }
        finally {
            MobPowerConfig.LONG_RANGE_STANDS.set(longRange);
            end(fight);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aStandComboKeepsNormalThresholdsAndScalesBoxGaps(GameTestHelper helper) {
        Fight fight = fight(helper);
        try {
            Mob mob = fight.mob();
            helper.assertTrue(fight.power().getPowerType().summon(mob, fight.power()), "Could not summon Crazy Diamond");
            fight.power().getSummonedStandEntity().summonLockTicks = 0;
            Ability punch = fight.power().getAbility("punch");
            helper.assertTrue(accepts(fight, punch, "<=2") && accepts(fight, punch, ">=2")
                            && !accepts(fight, punch, "<2") && !accepts(fight, punch, ">2"),
                    "A normal two-block combo changed its strict or inclusive boundary");
            resize(mob, 0.25D);
            double widths = (mob.getBbWidth() + fight.cow().getBbWidth()) / 2.0D;
            // The two-block step now spans 0.707 blocks between the nearest faces.
            fight.cow().setPos(mob.position().add(widths + 0.65D, 0, 0));
            helper.assertTrue(accepts(fight, punch, "<2") && !accepts(fight, punch, ">=2"),
                    "A shrunken Stand counted the widths of the two combatants against its combo reach");
            fight.cow().setPos(mob.position().add(-widths - 0.75D, 0, 0));
            helper.assertTrue(!accepts(fight, punch, "<=2") && accepts(fight, punch, ">2"),
                    "A shrunken Stand accepted a combo outside its scaled reach");
            fight.cow().setPos(mob.position().add(widths + 0.51D, 0, widths + 0.51D));
            helper.assertFalse(accepts(fight, punch, "<2"), "The combo ignored the diagonal gap");
            fight.cow().setPos(mob.position().add(0, mob.getBbHeight() + 0.75D, 0));
            helper.assertFalse(accepts(fight, punch, "<2"), "The combo ignored the vertical gap");
            resize(mob, 4.0D);
            widths = (mob.getBbWidth() + fight.cow().getBbWidth()) / 2.0D;
            fight.cow().setPos(mob.position().add(widths + 4.1D, 0, 0));
            helper.assertFalse(accepts(fight, punch, "<2"), "The enlarged Stand exceeded the twofold combo cap");
        }
        finally {
            end(fight);
        }
        helper.succeed();
    }

    private static boolean accepts(Fight fight, Ability punch, String distance) {
        return fight.goal().isAvailable(fight.power(), punch, new ComboStep("punch", distance, null), fight.cow());
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aColonySlotExemptsOnlyItsOwnSearchAimAndCombos(GameTestHelper helper) {
        Fight fight = fight(helper);
        try {
            Mob mob = fight.mob();
            var hamon = PowerClass.PLAYER_POWER.attachGet(mob);
            helper.assertTrue(hamon.trySetPowerType(ModPlayerPowers.HAMON.get()), "Could not give the husk Hamon");
            PlayerPowerMobGoal goal = new PlayerPowerMobGoal(mob);
            // Use the core's colony policy without requiring any particular Stand add-on.
            var colony = new EntityStandType(new StandStats(8, 8, 4, 12, 8, 8), new MovesetBuilder(),
                    MobsWithPowersAddon.id("scale_test_colony"), StandControlType.COLONY, 4, 12, false, false);
            helper.assertTrue(StandSlots.enable(mob, SETTER, 1), "Could not enable a second Stand slot");
            StandPower slot = StandSlots.power(mob, 1);
            helper.assertTrue(StandPowerTransitions.insert(slot, new StandInstance(colony)).applied(),
                    "Could not give the second slot a colony");
            resize(mob, 0.25D);
            StandSlots.inSlot(mob, 1, () -> {
                helper.assertTrue(fight.goal().maximumTargetRange(slot) == 12.5D
                                && fight.goal().comboScale(slot) == 1.0D, "The active colony inherited the user's size");
                helper.assertTrue(goal.maximumTargetRange(hamon) == 16.0D && goal.lookTarget().getMainEntity() != fight.cow()
                                && AbstractPowerMobGoal.lookTarget(mob, slot).getMainEntity() == fight.cow(),
                        "A colony's exemption changed Hamon targeting or lost its own manual aim");
                Ability overdrive = hamon.getAbility("hamon_overdrive");
                ComboStep step = new ComboStep("hamon_overdrive", "<2", null);
                helper.assertFalse(goal.isAvailable(hamon, overdrive, step, fight.cow()), "Hamon used the colony's reach");
                fight.cow().setPos(mob.position().add(1.15D, 0, 0));
                helper.assertTrue(goal.isAvailable(hamon, overdrive, step, fight.cow()),
                        "Hamon missed a target within its scaled edge-to-edge reach");
                return null;
            });
            helper.assertTrue(StandSlots.summon(mob, 1), "Could not summon the second slot");
            helper.assertTrue(fight.goal().maximumTargetRange(slot) == 12.5D && fight.goal().comboScale(slot) == 1.0D
                            && fight.goal().maximumTargetRange(fight.power()) == 6.25D,
                    "The summoned colony and the primary Stand used each other's reach");
        }
        finally {
            end(fight);
        }
        helper.succeed();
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
