package rotp.addons.cmoon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.cmoon.CMoonAddon;
import rotp.addons.cmoon.ability.CenterOfGravityAbility;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;

/**
 * 1.16 CenterOfGravity (holdToFire(10), no recovery) fired in the charge's 10th tick and its Stand's task ran the
 * perform's first tick in the Stand's next tick; once the field ran it was isCancelable to another action. The port
 * enters the perform at the end of the Stand's 10th tick: a punch pressed before the field's first tick waits (the
 * core's rule for a fired Stand charge, EntityActionInstance.isFiredStandCharge; 1.16 isCancelable let it cancel the
 * task there), one pressed after it replaces the field at once.
 */
@GameTestHolder(CMoonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CMoonCenterFiredTickGameTests {
    private static final short FIRST_PUNCH_KEY = 213;
    private static final short SECOND_PUNCH_KEY = 214;

    private CMoonCenterFiredTickGameTests() {}

    @GameTest(template = "empty", batch = "cmCenterFiredTick", timeoutTicks = 100)
    public static void aPunchWaitsForTheFieldsFirstTickThenReplacesIt(GameTestHelper helper) {
        GravityTestSupport.Actor actor = new GravityTestSupport.Actor(helper, false, false, false);
        helper.runAfterDelay(3, () -> {
            try {
                run(helper, actor);
            }
            finally {
                try { AbilityInput.keyRelease(FIRST_PUNCH_KEY, actor.user); }
                finally {
                    try { AbilityInput.keyRelease(SECOND_PUNCH_KEY, actor.user); }
                    finally { actor.close(); }
                }
            }
            helper.succeed();
        });
    }

    // Center of Gravity lifts creatures within 8 blocks at size 1; the user's body size scales the field.
    @GameTest(template = "empty", batch = "cmCenterBodySize", timeoutTicks = 100)
    public static void theFieldFollowsTheUsersBodySize(GameTestHelper helper) {
        GravityTestSupport.Actor actor = new GravityTestSupport.Actor(helper, false, false, false);
        helper.runAfterDelay(3, () -> {
            try {
                EntityActionInstance center = startCenter(actor);
                center.setPhase(ActionPhase.PERFORM, 1);
                for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                    actor.user.getAttribute(Attributes.SCALE).setBaseValue(size);
                    boolean near = lifts(actor, center, 6.0D);
                    boolean far = lifts(actor, center, 11.0D);
                    helper.assertTrue(near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                            + " the field held a cow 6 blocks off: " + near + ", one 11 blocks off: " + far);
                }
            }
            finally {
                actor.close();
            }
            helper.succeed();
        });
    }

    private static boolean lifts(GravityTestSupport.Actor actor, EntityActionInstance center, double above) {
        Cow cow = EntityType.COW.create(actor.level);
        cow.moveTo(actor.user.getX(), actor.user.getBoundingBox().maxY + above, actor.user.getZ(), 0, 0);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        try {
            actor.premise(actor.level.addFreshEntity(cow), "the cow was added");
            center.actionTick();
            return cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }
        finally {
            cow.discard();
        }
    }

    private static EntityActionInstance startCenter(GravityTestSupport.Actor actor) {
        Ability centerAbility = actor.power.getAbility(CMoonAddon.CENTER_OF_GRAVITY);
        var checked = actor.resolved(centerAbility);
        BufferingState held = BufferingState.clickOnly();
        AbilityInput.keyPress(GravityTestSupport.KEY, checked.ability, actor.user, null, InputMethod.HOLD,
                0, held, centerAbility.getAbilityId());
        EntityActionInstance center = actor.stand.getCurStandAction();
        actor.premise(held.isActionSuccess && center instanceof CenterOfGravityAbility.CenterAction,
                "real Center charge started");
        return center;
    }

    private static void run(GameTestHelper helper, GravityTestSupport.Actor actor) {
        Ability centerAbility = actor.power.getAbility(CMoonAddon.CENTER_OF_GRAVITY);
        var checked = actor.resolved(centerAbility);
        actor.premise(checked.conditionCheck.isPositive()
                && AbilityInput.withConditionCheck(checked, actor.user, InputMethod.HOLD), "Center input admitted");
        BufferingState held = BufferingState.clickOnly();
        AbilityInput.keyPress(GravityTestSupport.KEY, checked.ability, actor.user, null, InputMethod.HOLD,
                0, held, centerAbility.getAbilityId());
        EntityActionInstance center = actor.stand.getCurStandAction();
        actor.premise(held.isActionSuccess && center instanceof CenterOfGravityAbility.CenterAction
                && center.getPhase() == ActionPhase.BUTTON_CHARGE, "real Center charge started");

        // the charge has fired: the perform's first tick has not run yet
        center.setPhase(ActionPhase.PERFORM, 0);
        BufferingState early = pressPunch(actor, FIRST_PUNCH_KEY);
        helper.assertTrue(!early.isActionSuccess && early.shouldBuffer && actor.stand.getCurStandAction() == center
                        && !center.isOver() && center.getPhase() == ActionPhase.PERFORM,
                "the core keeps a fired Stand charge's perform until its first tick: a punch pressed before it must"
                        + " wait (started " + early.isActionSuccess + ", buffered " + early.shouldBuffer
                        + ", Stand action " + actor.stand.getCurStandAction() + ")");

        center.setPhase(ActionPhase.PERFORM, 1);
        BufferingState late = pressPunch(actor, SECOND_PUNCH_KEY);
        EntityActionInstance now = actor.stand.getCurStandAction();
        helper.assertTrue(late.isActionSuccess && !late.shouldBuffer && center.isOver() && now != null
                        && now != center && now.ability == actor.power.getAbility(CMoonAddon.PUNCH),
                "1.16 isCancelable: once its field ran, Center gives way to a punch at once (started "
                        + late.isActionSuccess + ", buffered " + late.shouldBuffer + ", Stand action " + now + ")");
    }

    private static BufferingState pressPunch(GravityTestSupport.Actor actor, short key) {
        Ability punch = actor.power.getAbility(CMoonAddon.PUNCH);
        var checked = actor.resolved(punch);
        actor.premise(AbilityInput.withConditionCheck(checked, actor.user, InputMethod.CLICK), "punch input admitted");
        BufferingState buffering = BufferingState.clickCanBuffer();
        AbilityInput.keyPress(key, checked.ability, actor.user, null, InputMethod.CLICK, 0, buffering,
                punch.getAbilityId());
        return buffering;
    }
}
