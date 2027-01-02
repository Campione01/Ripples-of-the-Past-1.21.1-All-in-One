package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOnePressGameTests.Scene;
import rotp.addons.twoh.net.OverwriteClientPayloads.PageClose;
import rotp.addons.twoh.net.OverwriteClientPayloads.PresetPick;
import rotp.addons.twoh.net.OverwriteClientPayloads.Press;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.TouchPress.Met;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.ArmsModeMotion;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandEntityAbility.AutoSummonMode;

/**
 * The core's arms' mode with this Stand (owner, R778 #812): its fists, its guard, the touch and the quick writes come by the
 * arms alone, everything else needs the whole of it.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohArmsModeGameTests {
    private static final String BATCH = "twoh_arms_mode";
    private static final short LEFT = 3;
    private static final short BAR = 4;

    private TwohArmsModeGameTests() {}

    /** His Stand is away and his client in the arms' mode; the quick write of slot 2 is chosen for the key. */
    private static final class Mode {
        final GameTestHelper helper;
        final Scene scene;
        boolean bodySeen;

        Mode(GameTestHelper helper, Scene scene) {
            this.helper = helper;
            this.scene = scene;
            scene.send(new PageClose(scene.nonce));
            scene.power.getPowerType().forceUnsummon(scene.player, scene.power);
            helper.assertTrue(!scene.power.isSummoned(), "The fixture could not put his Stand away");
            scene.byArms = true;
            helper.onEachTick(() -> bodySeen |= stand() != null && !stand().isArmsOnlyMode());
        }

        StandEntity stand() {
            return scene.power.getSummonedStandEntity();
        }

        void armsOut(String after) {
            var stand = stand();
            helper.assertTrue(stand != null && stand.isArmsOfMode() && stand.showArm(InteractionHand.MAIN_HAND)
                    && stand.showArm(InteractionHand.OFF_HAND), "Both arms must be out after " + after + ": " + stand
                    + " " + scene.actionBar);
        }

        void gone() {
            helper.assertTrue(stand() == null, "The arms are still out");
        }

        void noBody() {
            helper.assertTrue(!bodySeen, "The body came in the arms' mode");
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void onlyFistsGuardAndTouchHaveAnArmsForm(GameTestHelper helper) {
        var scene = new Scene(helper);
        var expected = new TreeMap<String, AutoSummonMode>(Map.of("punch", AutoSummonMode.MAIN_ARM,
                "barrage", AutoSummonMode.ARMS, "heavy_punch", AutoSummonMode.ARMS, "guard", AutoSummonMode.ARMS,
                "overwrite_touch", AutoSummonMode.ARMS));
        var found = new TreeMap<String, AutoSummonMode>();
        for (var name : List.of("punch", "barrage", "heavy_punch", "guard", "overwrite_touch", "grab", "takedown", "rush_attack",
                "knife_attack", "knife_volley", "dark_energy", "dark_tornado", "lightning_strike", "whirlwind", "black_hole",
                "over_heaven", "ascension", TwohRealm.ABILITY_NAME)) {
            var arms = scene.power.getAbility(name) instanceof StandEntityAbility move
                    ? move.armsForm(scene.power, scene.player) : null;
            if (arms != null) found.put(name, arms);
        }
        helper.assertTrue(found.equals(expected), "By the arms alone: " + found);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void xTouchesWithTheArmsThatThenGoBack(GameTestHelper helper) {
        var mode = new Mode(helper, new Scene(helper));
        mode.scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, false);
        helper.assertTrue(mode.stand() != null && mode.stand().isArmsOfMode(), "The fist did not come by an arm");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(mode.stand() != null && mode.stand().getCurStandAction() == null,
                "Setup: the arm does not rest")).thenExecute(() -> {
                    // one arm is out, and the touch needs both
                    mode.scene.pressX();
                    mode.armsOut("the key");
                    helper.assertTrue(mode.stand().getCurStandAction() != null && mode.stand().getCurStandAction().ability
                            == mode.scene.power.getAbility("overwrite_touch"), "The touch did not start: " + mode.scene.actionBar);
                }).thenWaitUntil(mode::gone).thenExecute(mode::noBody).thenSucceed();
    }

    /** The arms rest and go back right after a write on a creature, with its word spoken: not a tick longer than the core has it. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void afterATouchAtACowTheArmsGoAtOnce(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        cow.removeFreeWill();
        cow.setHealth(1);
        scene.keep(TwohOnePressGameTests.HEAL_ANOTHER, 2);
        scene.send(new PresetPick(2));
        var mode = new Mode(helper, scene);
        scene.player.setPos(cow.getX(), cow.getY(), cow.getZ() - 1.5);
        scene.player.setYRot(0);
        scene.player.setYHeadRot(0);
        scene.player.setXRot(20);
        long pressed = helper.getTick();
        scene.pressX();
        mode.armsOut("the key");
        var busy = new long[] {pressed};
        helper.onEachTick(() -> {
            var action = mode.stand() != null ? mode.stand().getCurStandAction() : null;
            if (action != null && action.ability != ModSpecialActions.STAND_UNSUMMON.get()) busy[0] = helper.getTick();
        });
        helper.startSequence().thenWaitUntil(mode::gone).thenExecute(() -> {
            long gone = helper.getTick();
            helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "The touch did not write on the cow: " + scene.charges + " "
                    + scene.actionBar);
            helper.assertTrue(gone - busy[0] <= ArmsModeMotion.REST_TICKS + ArmsModeMotion.BACK_TICKS + 1,
                    "The arms went " + (gone - busy[0]) + " ticks after the touch had ended, " + (gone - pressed) + " after the press");
            LogUtils.getLogger().info("A touch at a cow: over after {} ticks, the arms gone after {}", busy[0] - pressed,
                    gone - pressed);
            mode.noBody();
            cow.discard();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void theStripOpensWithoutTheArmsAndWritesWithThem(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        cow.removeFreeWill();
        cow.setHealth(1);
        scene.keep(TwohOnePressGameTests.HEAL_ANOTHER, 2);
        var mode = new Mode(helper, scene);
        scene.player.setPos(cow.getX(), cow.getY(), cow.getZ() - 1.5);
        scene.player.setYRot(0);
        scene.player.setYHeadRot(0);
        scene.player.setXRot(20);
        scene.openStrip();
        helper.assertTrue(!scene.power.isSummoned() && scene.actionBar.isEmpty(),
                "Opening the strip brought the Stand or its arms out, or he was told something: " + scene.actionBar);
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            var chest = cow.getBoundingBox().getCenter();
            scene.send(new Press(2, TouchPress.NO_FACTS, Met.of(cow, chest)));
            mode.armsOut("the strip");
        }).thenWaitUntil(() -> helper.assertTrue(cow.getHealth() == cow.getMaxHealth(),
                "The arms did not write on the cow: " + scene.charges + " " + scene.actionBar))
                .thenWaitUntil(mode::gone).thenExecute(() -> {
                    mode.noBody();
                    cow.discard();
                }).thenSucceed();
    }

    /** A spoken write is no action of the Stand: without the arms he would fall silent. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void theArmsStayWhileHeSpeaksAndGoAfterIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        var order = scene.area(16);
        scene.keep(order, 2);
        scene.send(new PresetPick(2));
        var mode = new Mode(helper, scene);
        scene.pressX();
        mode.armsOut("the first word");
        scene.started(TwohOnePressGameTests.AREA_TICKS);
        var lost = new ArrayList<String>();
        helper.startSequence().thenExecuteFor(TwohOnePressGameTests.AREA_TICKS - 1, () -> {
            if (mode.stand() == null) lost.add("the arms went at " + helper.getTick());
        }).thenWaitUntil(() -> helper.assertTrue(scene.rules().size() == 1, "The write did not come: " + scene.charges))
                .thenWaitUntil(mode::gone).thenExecute(() -> {
                    helper.assertTrue(lost.isEmpty(), "While he spoke " + lost);
                    mode.noBody();
                }).thenSucceed();
    }

    /**
     * What needs the whole Stand calls it in the same press: one that the core used to refuse while it is away, and two that
     * ask for it themselves, before the press and in it.
     */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void aSkillOfTheBodyCallsItInOnePress(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        cow.removeFreeWill();
        var mode = new Mode(helper, scene);
        scene.byArms = false;
        for (var skill : List.of(Map.entry("rush_attack", InputEventType.PRESS_CLICK),
                Map.entry("black_hole", InputEventType.PRESS_HOLD), Map.entry("over_heaven", InputEventType.PRESS_HOLD))) {
            scene.press(BAR, skill.getKey(), skill.getValue(), false);
            var stand = mode.stand();
            // Over Heaven is its user's to perform
            var action = skill.getKey().equals("over_heaven") ? LivingComponentAction.getCurEntityAction(scene.player, PowerClass.STAND)
                    : stand != null ? stand.getCurStandAction() : null;
            helper.assertTrue(stand != null && stand.isAddedToLevel() && !stand.isArmsOnlyMode() && action != null
                    && action.ability == scene.power.getAbility(skill.getKey()),
                    skill.getKey() + " did not come with its Stand: " + stand + " " + action + " " + scene.actionBar);
            // a charge lets no other move through while it is held
            scene.power.interruptHeldInputs();
            scene.power.getPowerType().forceUnsummon(scene.player, scene.power);
        }
        helper.assertTrue(scene.charges(ChargePhase.START).size() == 1, "Over Heaven did not begin to charge: " + scene.charges);
        cow.discard();
        helper.succeed();
    }

    /** The mode has ended and its arms are not back yet: the key calls the whole Stand, as it does while it is away. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void outsideTheModeXCallsTheWholeStandToItsArms(GameTestHelper helper) {
        var mode = new Mode(helper, new Scene(helper));
        mode.scene.pressX();
        mode.armsOut("the key");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(mode.stand() != null && mode.stand().getCurStandAction() == null,
                "Setup: the arms do not rest")).thenExecute(() -> {
                    mode.scene.byArms = false;
                    mode.scene.pressX();
                    helper.assertTrue(mode.stand() != null && !mode.stand().isArmsOnlyMode()
                            && mode.stand().getCurStandAction() != null, "The whole Stand did not come: " + mode.scene.actionBar);
                }).thenSucceed();
    }
}
