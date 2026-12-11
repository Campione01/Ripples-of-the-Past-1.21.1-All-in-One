package rotp.addons.stand_bearing_creatures.entity.goal;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

/**
 * The per-Stand tactic hook of the mob Stand AI (R773 STANDPOOL, MobStandTactics): at the AI's 20-tick think the Stand's
 * own tactic is asked first and may claim the think, which skips the press pick; one that does not claim, or throws,
 * leaves the pick as it was; a Stand with no tactic is unchanged; out of combat the tactic still thinks. A husk with
 * Crazy Diamond fights a cow two blocks away; the goal is ticked by hand.
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandTacticGameTests {
    private static final ResourceLocation CRAZY_DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "crazy_diamond");

    private MobStandTacticGameTests() {}

    /** What one fight of 20 goal ticks did: the tactic's thinks and the goal's press picks. */
    private record Run(List<MobStandTacticContext> thinks, int picks, Mob mob, Cow cow) {}

    private static Run fight(GameTestHelper helper, Function<List<MobStandTacticContext>, MobStandTactic> tactic,
            boolean withTarget, int ticks) {
        var level = helper.getLevel();
        Mob mob = EntityType.HUSK.create(level);
        Cow cow = EntityType.COW.create(level);
        helper.assertTrue(mob != null && cow != null, "Missing mob fixtures");
        List<MobStandTacticContext> thinks = new ArrayList<>();
        MobStandTactic registered = tactic != null ? tactic.apply(thinks) : null;
        StandPower power = null;
        try {
            Vec3 pos = TemplateChunkLayout.absolute(helper, new Vec3(2.5D, 2.0D, 2.5D), -1.5D, 6.5D, 0.5D, 4.5D);
            mob.moveTo(pos.x, pos.y, pos.z, -90.0F, 0.0F);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            cow.moveTo(pos.x + 2.0D, pos.y, pos.z, 0.0F, 0.0F);
            cow.setNoAi(true);
            cow.setNoGravity(true);
            level.addFreshEntity(mob);
            level.addFreshEntity(cow);
            helper.assertTrue(MobPowerUtil.isEligibleMob(mob)
                            && MobPowerUtil.grantStand(mob, ModStands.CRAZY_DIAMOND.get(), true),
                    "Setup: could not give the husk Crazy Diamond.");
            power = StandPower.get(mob);
            power.setStamina(power.getMaxStamina());
            if (registered != null) {
                helper.assertTrue(MobStandTactics.register(CRAZY_DIAMOND, registered),
                        "Setup: Crazy Diamond already had a tactic");
            }
            if (withTarget) {
                mob.setTarget(cow);
            }
            StandPowerMobGoal goal = new StandPowerMobGoal(mob);
            for (int tick = 0; tick < ticks; tick++) {
                goal.tick();
            }
            return new Run(thinks, goal.picksMade(), mob, cow);
        }
        finally {
            if (registered != null) {
                MobStandTactics.unregister(CRAZY_DIAMOND, registered);
            }
            if (power != null && power.isSummoned()) {
                power.getPowerType().forceUnsummon(mob, power);
            }
            mob.discard();
            cow.discard();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_tactics")
    public static void aClaimingTacticStopsThePressPick(GameTestHelper helper) {
        Run run = fight(helper, thinks -> context -> thinks.add(context), true, 20);
        helper.assertTrue(run.thinks().size() == 1,
                "The tactic was asked " + run.thinks().size() + " times in one 20-tick think, not once");
        MobStandTacticContext context = run.thinks().get(0);
        helper.assertTrue(context.mob() == run.mob() && context.target() == run.cow() && context.inCombat()
                        && context.power() == StandPower.get(run.mob()),
                "The tactic was not asked with the husk, its cow, its Stand power and in combat: " + context);
        helper.assertTrue(run.picks() == 0, "The claimed think still made " + run.picks() + " press pick(s)");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_tactics")
    public static void aTacticThatDoesNotClaimLeavesThePressPick(GameTestHelper helper) {
        Run run = fight(helper, thinks -> context -> {
            thinks.add(context);
            return false;
        }, true, 20);
        helper.assertTrue(run.thinks().size() == 1 && run.picks() == 1,
                "Asked " + run.thinks().size() + " times with " + run.picks() + " picks; once and one pick expected");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_tactics")
    public static void aTacticThatThrowsFallsThroughToThePressPick(GameTestHelper helper) {
        Run run = fight(helper, thinks -> context -> {
            thinks.add(context);
            throw new IllegalStateException("a test tactic that fails");
        }, true, 20);
        helper.assertTrue(run.thinks().size() == 1 && run.picks() == 1,
                "The think of a throwing tactic gave " + run.thinks().size() + " asks and " + run.picks()
                        + " picks; it should go on to the press pick");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_tactics")
    public static void aStandWithNoTacticPicksAsBefore(GameTestHelper helper) {
        helper.assertTrue(MobStandTactics.forStand(CRAZY_DIAMOND) == null, "Setup: Crazy Diamond has a tactic");
        Run run = fight(helper, null, true, 20);
        helper.assertTrue(run.picks() == 1, "With no tactic the think made " + run.picks() + " picks, not 1");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_tactics")
    public static void outOfCombatTheTacticStillThinks(GameTestHelper helper) {
        Run run = fight(helper, thinks -> context -> thinks.add(context), false, 40);
        helper.assertTrue(run.thinks().size() == 2,
                "Out of combat the tactic was asked " + run.thinks().size() + " times in 40 ticks, not twice");
        MobStandTacticContext context = run.thinks().get(0);
        helper.assertTrue(context.target() == null && !context.inCombat() && context.mob() == run.mob(),
                "Out of combat the tactic was not asked without a target and out of combat: " + context);
        helper.assertTrue(run.picks() == 0, "Out of combat the goal made " + run.picks() + " press picks");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_tactics")
    public static void aSecondTacticForTheSameStandIsRefused(GameTestHelper helper) {
        MobStandTactic first = context -> true;
        MobStandTactic second = context -> false;
        try {
            helper.assertTrue(MobStandTactics.register(CRAZY_DIAMOND, first), "Setup: the first tactic was refused");
            helper.assertFalse(MobStandTactics.register(CRAZY_DIAMOND, second), "A second tactic was accepted");
            helper.assertTrue(MobStandTactics.forStand(CRAZY_DIAMOND) == first,
                    "The second registration replaced the first");
            helper.assertFalse(MobStandTactics.unregister(CRAZY_DIAMOND, second),
                    "Unregistering a tactic that is not the Stand's removed the Stand's");
        }
        finally {
            MobStandTactics.unregister(CRAZY_DIAMOND, first);
        }
        helper.assertTrue(MobStandTactics.forStand(CRAZY_DIAMOND) == null, "The first tactic is still registered");
        helper.succeed();
    }
}
