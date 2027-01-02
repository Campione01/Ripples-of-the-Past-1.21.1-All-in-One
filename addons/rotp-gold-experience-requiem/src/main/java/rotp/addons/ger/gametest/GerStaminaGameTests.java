package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerBeamEntity;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandTuning;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/**
 * The 1.16 framework never gated a Stand action on stamina: StandEntityTask
 * paid the cost at perform and ignored the result, and a short bar emptied.
 * Only an ability's own code checked stamina.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerStaminaGameTests {
    private GerStaminaGameTests() {}

    static String warningKey(ConditionCheck check) {
        Component warning = check.getWarning();
        return warning != null && warning.getContents() instanceof TranslatableContents message
                ? message.getKey()
                : String.valueOf(warning);
    }

    static boolean sentStaminaMessage(Actor actor) {
        return actor.received().stream().anyMatch(packet -> packet instanceof ClientboundSystemChatPacket chat
                && chat.content().getContents() instanceof TranslatableContents message
                && message.getKey().contains("stamina"));
    }

    /** 1.16 UndiePunch had no stamina condition; its 100 cost drains a short bar to 0. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_stamina_undie")
    public static void undieStartsOnAShortBarAndDrainsIt(GameTestHelper helper) {
        new Sequence(helper, "stamina/undie", 150) {
            private Actor actor;
            private ObservedCow cow;
            private EntityActionInstance punch;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        actor = scene.actor();
                        cow = scene.cow(scene.origin.add(0, 0, 1.5));
                        actor.power().setStamina(30);
                        scene.premise(!actor.power().isStaminaInfinite(), "stamina is in use");
                        stage = 1;
                    }
                    case 1 -> {
                        punch = scene.pressAction(actor, cow, "ger_undie_punch", "ger_undie_punch",
                                InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                        stage = 2;
                    }
                    case 2 -> {
                        if (punch.getPhase() == ActionPhase.WINDUP) {
                            // the bar the punch meets, whatever it regenerates meanwhile
                            actor.power().setStamina(30);
                        }
                        if (punch.punchedTarget != null) {
                            scene.log("stamina=" + actor.power().getStamina() + " hurts=" + cow.hurts);
                            helper.assertTrue(!cow.hurts.isEmpty(), scene.id + ": the Undie did not land");
                            helper.assertTrue(actor.power().getStamina() < 1,
                                    scene.id + ": the bar kept " + actor.power().getStamina());
                            helper.assertTrue(!sentStaminaMessage(actor), scene.id + ": a stamina message was sent");
                            return true;
                        }
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * 1.16 Disabler.checkSpecificConditions refused a bar under 100 with
     * no_stamina, in Resolve too. It is weighed as it is paid, at the press and
     * again before it is taken: a refused one takes nothing and leaves no cooldown.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_stamina_disabler")
    public static void disablerKeepsTheDonorStaminaCondition(GameTestHelper helper) {
        new Sequence(helper, "stamina/disabler", 150) {
            private static final float TOO_LITTLE = 30;
            private Actor actor;
            private ObservedCow cow;
            private EntityActionInstance disabler;
            private final List<String> phases = new ArrayList<>();
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        actor = scene.actor();
                        cow = scene.cow(scene.origin.add(0, 0, 4));
                        StandEntityAbility ability = (StandEntityAbility) actor.power().getAbility("ger_disabler");
                        actor.power().setStamina(50);
                        ConditionCheck shortBar = ability.checkSpecificConditions(actor.power());
                        actor.user().addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200, 0));
                        ConditionCheck inResolve = ability.checkSpecificConditions(actor.power());
                        actor.user().removeEffect(ModStatusEffects.RESOLVE);
                        actor.power().setStamina(100);
                        ConditionCheck paid = ability.checkSpecificConditions(actor.power());
                        scene.log("short=" + warningKey(shortBar) + " resolve=" + warningKey(inResolve)
                                + " paid=" + paid.isPositive());
                        helper.assertTrue(!shortBar.isPositive()
                                        && warningKey(shortBar).equals("jojo.message.action_condition.no_stamina"),
                                scene.id + ": 50 stamina gave " + warningKey(shortBar));
                        helper.assertTrue(!inResolve.isPositive(),
                                scene.id + ": Resolve lifted the Disabler's stamina condition");
                        helper.assertTrue(paid.isPositive(), scene.id + ": 100 stamina was refused");
                        // a server that lets every skill cost twice as much
                        StandTuning tuning = actor.type().getTuning();
                        scene.onClose(tuning::restoreDefaults);
                        JsonObject dearer = new JsonObject();
                        dearer.addProperty(StandTuning.Percent.STAMINA_COSTS.nameInJson, 200);
                        tuning.applyConfig(dearer);
                        actor.power().setStamina(150);
                        String atTwice = warningKey(ability.checkSpecificConditions(actor.power()));
                        tuning.restoreDefaults();
                        helper.assertTrue(atTwice.equals("jojo.message.action_condition.no_stamina"),
                                scene.id + ": 150 stamina at twice the price gave " + atTwice);
                        actor.power().setStamina(100);
                        stage = 1;
                    }
                    case 1 -> {
                        disabler = scene.pressAction(actor, null, "ger_disabler", "ger_disabler",
                                InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                        AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                        scene.premise(actor.power().isAbilityOnCooldown("ger_disabler"), "the press sets the cooldown");
                        // gone between the press and the tick it takes effect in
                        actor.power().setStamina(TOO_LITTLE);
                        phases.add(String.valueOf(disabler.getPhase()));
                        stage = 2;
                    }
                    case 2 -> {
                        if (actor.stand().getCurStandAction() != disabler) {
                            scene.log("phases=" + phases + " current=" + actor.stand().getCurStandAction()
                                    + " stamina=" + actor.power().getStamina()
                                    + " disabled=" + GoldExperienceRequiemAddon.livingState(cow).disablerActive());
                            helper.assertTrue(phases.contains("PERFORM"),
                                    scene.id + ": the Disabler ended without a perform: " + phases);
                            helper.assertTrue(!GoldExperienceRequiemAddon.livingState(cow).disablerActive(),
                                    scene.id + ": a bar too short still disabled the cow");
                            helper.assertTrue(sentStaminaMessage(actor) && actor.power().getStamina() >= TOO_LITTLE
                                            && !actor.power().isAbilityOnCooldown("ger_disabler"),
                                    scene.id + ": the refused Disabler left " + actor.power().getStamina() + " stamina and "
                                            + actor.power().getAbilityCooldown("ger_disabler") + " ticks of cooldown, told "
                                            + sentStaminaMessage(actor));
                            return true;
                        }
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * R778: the add-on's 1.2.3 asks for the stamina first, where 1.0.0 emptied a short bar and shot nothing. A press of
     * either Life Shot on a short bar takes nothing, and a single shot whose bar runs out before its first tick neither.
     * In Resolve a short bar is enough, as for every Stand skill.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_stamina_life_shot")
    public static void aLifeShotOnAShortBarIsRefusedAndTakesNothing(GameTestHelper helper) {
        new Sequence(helper, "stamina/life-shot", 150) {
            private static final String SINGLE = GoldExperienceRequiemAddon.GER_LIFE_SHOT_NAME;
            private static final String TRIPLE = GoldExperienceRequiemAddon.GER_LIFE_SHOT_MULTI_NAME;
            private static final int MATERIAL = 6;
            private Actor actor;
            private EntityActionInstance shot;
            private long inputs;
            private int stage;

            @Override
            boolean step() {
                switch (stage++) {
                    case 0 -> {
                        actor = scene.actor();
                        actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, MATERIAL));
                        GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
                        lifeforms.learnAllValidLifeforms(scene.level);
                        lifeforms.setSelected(lifeforms.selectedOrFirstMetId(scene.level));
                        scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()),
                                "a lifeform is chosen");
                        actor.power().setStamina(50);
                    }
                    case 1 -> press(SINGLE, InputEventType.PRESS_CLICK);
                    case 2 -> {
                        refused(SINGLE, 50);
                        press(TRIPLE, InputEventType.PRESS_HOLD);
                    }
                    case 3 -> {
                        refused(TRIPLE, 50);
                        actor.power().setStamina(actor.power().getMaxStamina());
                    }
                    case 4 -> {
                        press(SINGLE, InputEventType.PRESS_CLICK);
                        shot = actor.stand().getCurStandAction();
                        scene.premise(shot != null && actor.power().isAbilityOnCooldown(SINGLE) && beams() == 0,
                                "a full bar lets the single shot begin");
                        actor.power().setStamina(30);
                    }
                    case 5 -> {
                        if (actor.stand().getCurStandAction() == shot) {
                            stage = 5;
                            return false;
                        }
                        refused(SINGLE, 30);
                        actor.user().addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200, 0));
                        actor.power().setStamina(50);
                    }
                    case 6 -> press(SINGLE, InputEventType.PRESS_CLICK);
                    default -> {
                        if (beams() == 0) {
                            return false;
                        }
                        helper.assertTrue(actor.user().getOffhandItem().getCount() == MATERIAL - 1
                                        && actor.power().getStamina() < 50,
                                scene.id + ": the shot in Resolve left " + actor.user().getOffhandItem() + " and "
                                        + actor.power().getStamina() + " stamina");
                        return true;
                    }
                }
                return false;
            }

            private void press(String name, InputEventType how) {
                actor.received().clear();
                GameTestClientPackets.send(actor.user(), ClAbilityInputPacket.keyPress(
                        InputKeyId.keyboardMouse(0, InputKey.X.keyCode), ++inputs, actor.user(),
                        actor.power().getAbility(SINGLE), actor.power().getAbility(name), how, 0),
                        ClAbilityInputPacket.Handler::new);
            }

            private void refused(String name, float bar) {
                boolean told = actor.received().stream().anyMatch(packet -> packet instanceof ClientboundSystemChatPacket chat
                        && chat.content().getContents() instanceof TranslatableContents text
                        && text.getKey().equals("jojo.message.action_condition.not_enough_stamina"));
                helper.assertTrue(told && actor.stand().getCurStandAction() == null && beams() == 0
                                && actor.power().getStamina() >= bar && !actor.power().isAbilityOnCooldown(name)
                                && actor.user().getOffhandItem().getCount() == MATERIAL,
                        scene.id + ": " + name + " with " + bar + " stamina: told " + told + ", action "
                                + actor.stand().getCurStandAction() + ", beams " + beams() + ", stamina "
                                + actor.power().getStamina() + ", cooldown " + actor.power().getAbilityCooldown(name)
                                + ", offhand " + actor.user().getOffhandItem());
            }

            private int beams() {
                return scene.level.getEntitiesOfClass(GerBeamEntity.class,
                        actor.user().getBoundingBox().inflate(32)).size();
            }
        }.start();
    }

    /** 1.16 ReturnToZero.checkSpecificConditions refused a bar under 200 with no_stamina, in Resolve too: with a mark the zero does. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_stamina_rtz")
    public static void returnToZeroKeepsTheDonorStaminaCondition(GameTestHelper helper) {
        new Sequence(helper, "stamina/rtz", 80) {
            private Actor actor;
            private GerRtzUses uses;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    uses = new GerRtzUses(scene, actor);
                }
                if (!uses.begun()) {
                    return false;
                }
                StandEntityAbility ability = (StandEntityAbility) actor.power().getAbility("ger_return_to_zero");
                actor.power().setStamina(150);
                ConditionCheck shortBar = ability.checkSpecificConditions(actor.power());
                actor.user().addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200, 0));
                ConditionCheck inResolve = ability.checkSpecificConditions(actor.power());
                actor.user().removeEffect(ModStatusEffects.RESOLVE);
                actor.power().setStamina(200);
                ConditionCheck paid = ability.checkSpecificConditions(actor.power());
                scene.log("short=" + warningKey(shortBar) + " resolve=" + warningKey(inResolve)
                        + " paid=" + paid.isPositive());
                helper.assertTrue(!shortBar.isPositive()
                                && warningKey(shortBar).equals("jojo.message.action_condition.no_stamina"),
                        scene.id + ": 150 stamina gave " + warningKey(shortBar));
                helper.assertTrue(!inResolve.isPositive()
                                && warningKey(inResolve).equals("jojo.message.action_condition.no_stamina"),
                        scene.id + ": in Resolve 150 stamina gave " + warningKey(inResolve));
                helper.assertTrue(paid.isPositive(), scene.id + ": 200 stamina was refused");
                return true;
            }
        }.start();
    }
}
