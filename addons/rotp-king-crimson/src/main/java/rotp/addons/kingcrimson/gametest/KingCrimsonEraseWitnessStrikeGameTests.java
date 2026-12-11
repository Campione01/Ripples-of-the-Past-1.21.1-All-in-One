package rotp.addons.kingcrimson.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * UF4-CK-D03: a player whom a witness rule lets act freely in another's erase (Gold Experience Requiem's holder who
 * controls his own Stand near the eraser) strikes the eraser with his Stand as he strikes anyone; the one it does not let
 * in still strikes nothing there.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseWitnessStrikeGameTests {
    private static final String WITNESS = "kc_test_strike_witness";
    private static final String ERASER = "kc_test_strike_eraser";
    private static final short CONTROL_KEY = 31;
    private static final short ATTACK_KEY = 32;
    private static boolean ruleRegistered;

    private KingCrimsonEraseWitnessStrikeGameTests() {}

    // The three answers Gold Experience Requiem gives for its holder.
    private static synchronized void registerRule() {
        if (ruleRegistered) {
            return;
        }
        TimeEraseWitnesses.register(KingCrimsonAddon.id("gametest_strike_witness"),
                (witness, eraser, question) -> witness.getTags().contains(WITNESS) && eraser.getTags().contains(ERASER),
                TimeEraseWitnesses.Question.SEES_ERASER, TimeEraseWitnesses.Question.KEEPS_PLACE,
                TimeEraseWitnesses.Question.ACTS_FREELY);
        ruleRegistered = true;
    }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "kc_witness_strike_punch")
    public static void aWitnessWhoActsFreelyPunchesTheEraserWithTheStandHeControls(GameTestHelper helper) {
        strike(helper, "punch", true, true);
    }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "kc_witness_strike_heavy")
    public static void aWitnessWhoActsFreelyHeavyPunchesTheEraserWithTheStandHeControls(GameTestHelper helper) {
        strike(helper, "heavy_punch", true, true);
    }

    // No aim came with the press: the strike aims again from the eyes of the Stand, which look at him.
    @GameTest(template = "empty", timeoutTicks = 140, batch = "kc_witness_strike_again")
    public static void aWitnessWhoActsFreelyStrikesTheEraserHisStandLooksAtWithNoAimSent(GameTestHelper helper) {
        strike(helper, "punch", true, false);
    }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "kc_witness_strike_none")
    public static void aPlayerNoRuleLetsInStillMissesTheEraserWithTheStandHeControls(GameTestHelper helper) {
        strike(helper, "punch", false, true);
    }

    private static void strike(GameTestHelper helper, String attack, boolean witness, boolean aimSent) {
        registerRule();
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(12, 8);
        ServerPlayer eraser = fixture.player("kc-struck-eraser", 7.5D, 2.0D, 3.5D);
        ServerPlayer striker = fixture.player("kc-striker", 4.5D, 2.0D, 4.5D);
        fixture.kingCrimson(eraser, 4);
        StandEntity stand = fixture.kingCrimson(striker, 4).getSummonedStandEntity();
        eraser.addTag(ERASER);
        if (witness) {
            striker.addTag(WITNESS);
        }
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        fixture.onClose(() -> server.setPvpAllowed(pvp));
        fixture.onClose(() -> {
            AbilityInput.keyRelease(ATTACK_KEY, striker);
            AbilityInput.keyRelease(CONTROL_KEY, striker);
            LivingComponentAction.getComponent(stand).setAction(null, SyncType.NO_SYNC);
            if (striker.hasData(ModDataAttachmentTypes.CONTROLLER)) {
                striker.getData(ModDataAttachmentTypes.CONTROLLER).stopControlling();
            }
        });
        EntityActionInstance[] action = new EntityActionInstance[1];
        float[] health = new float[1];
        boolean[] performed = new boolean[1];
        boolean[] done = new boolean[1];
        helper.runAfterDelay(1, () -> fixture.guarded(() -> {
            press(helper, striker, "manual_control", CONTROL_KEY);
            helper.assertTrue(stand.isManuallyControlled(), "Setup: the striker does not control his Stand");
            helper.assertTrue(fixture.startFullErase(eraser).isActionSuccess, "Setup: Time Erase did not start");
        }));
        helper.runAfterDelay(8, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(eraser), "Setup: the eraser is not erasing");
            helper.assertTrue(TimeEraseWitnesses.actsFreely(striker, eraser) == witness,
                    "Setup: the rule answers " + !witness + " for the striker");
            // in his erase he walks off the body he left, and turns to the striker
            Vec3 to = helper.absoluteVec(new Vec3(7.5D, 2.0D, 5.5D));
            eraser.moveTo(to.x, to.y, to.z, 90.0F, 0.0F);
            eraser.setYHeadRot(90.0F);
            Vec3 at = helper.absoluteVec(new Vec3(6.3D, 2.0D, 5.5D));
            stand.moveTo(at.x, at.y, at.z, -90.0F, 0.0F);
            aimAt(stand, eraser);
            stand.setFinisherMeter(0);
            // the aim his client sends for the Stand he controls
            LivingComponentAction.getComponent(stand).entityAim
                    .setTarget(aimSent ? new ActionTarget(eraser) : ActionTarget.EMPTY);
            health[0] = eraser.getHealth();
            action[0] = press(helper, striker, attack, ATTACK_KEY);
        }));
        helper.onEachTick(() -> {
            if (action[0] == null || done[0]) {
                return;
            }
            fixture.guarded(() -> {
                EntityActionInstance strike = action[0];
                if (eraser.getHealth() < health[0]) {
                    done[0] = true;
                    helper.assertTrue(witness, "The " + attack + " of a player no rule lets in hit the eraser");
                    Entity struck = strike.punchedTarget != null ? strike.punchedTarget.getMainEntity() : null;
                    helper.assertTrue(struck == eraser, "The eraser was hurt, but the " + attack + " struck " + struck);
                    fixture.succeed();
                    return;
                }
                boolean current = LivingComponentAction.getCurEntityAction(stand) == strike;
                performed[0] |= current && strike.getPhase() == ActionPhase.PERFORM;
                if (current && strike.getPhase() != ActionPhase.RECOVERY) {
                    return;
                }
                done[0] = true;
                helper.assertTrue(performed[0], "Setup: the " + attack + " ended before it struck");
                helper.assertTrue(!witness, "The " + attack + " of the witness who acts freely missed the eraser: struck "
                        + (strike.punchedTarget != null ? strike.punchedTarget.getMainEntity() : null)
                        + ", eraser health " + eraser.getHealth() + " of " + health[0]
                        + ", Stand " + String.format("%.2f", stand.distanceTo(eraser)) + " from him");
                helper.assertTrue(KingCrimsonEraseFixture.erasing(eraser), "The eraser's erase ended");
                fixture.succeed();
            });
        });
    }

    // The key as a client presses it, through the production input path.
    private static EntityActionInstance press(GameTestHelper helper, ServerPlayer user, String name, short key) {
        StandPower power = StandPower.get(user);
        Ability base = power.getAbility(name);
        helper.assertTrue(base != null, "Setup: no ability " + name);
        var selected = power.updateAvailableMoves().getContextVariationContainer(base);
        helper.assertTrue(selected != null && selected.ability.name().equals(name)
                && AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK),
                "Setup: " + name + " is not what the key presses");
        BufferingState buffer = BufferingState.clickOnly();
        var input = AbilityInput.keyPress(key, selected.ability, user, null, InputMethod.CLICK, 0, buffer,
                base.getAbilityId());
        helper.assertTrue(buffer.isActionSuccess, "Setup: the press of " + name + " failed");
        return input != null && input.action instanceof EntityActionInstance action ? action
                : LivingComponentAction.getCurEntityAction(power.getSummonedStandEntity());
    }

    private static void aimAt(Entity viewer, Entity target) {
        Vec3 offset = target.getBoundingBox().getCenter().subtract(viewer.getEyePosition());
        viewer.setYRot((float) Math.toDegrees(Math.atan2(-offset.x, offset.z)));
        viewer.setYHeadRot(viewer.getYRot());
        viewer.setXRot((float) -Math.toDegrees(Math.atan2(offset.y, offset.horizontalDistance())));
    }
}
