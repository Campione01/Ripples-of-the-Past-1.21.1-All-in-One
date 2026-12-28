package rotp.addons.ger.gametest;

import java.util.Map;

import com.mojang.datafixers.util.Pair;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.InputBindTemplate;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

/**
 * Requiem's grab and throw come from the core humanoid contract, as Star Platinum's do: the grab is a tap and the charged heavy
 * a hold of the one key mapping (Shift + right click), the throw a hold of the mapping that is the plain right click while
 * a target is held, and the heavy punch and the guard stay on the plain right click. The binds, then the moves
 * through the keys they are on.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerGrabThrowGameTests {
    /** Stand-ins for the key ids the client reports for the grab mapping and for the throw mapping. */
    private static final short GRAB_KEY = 406;
    private static final short THROW_KEY = 407;
    private static final String HEAVY = "ger_stand_heavy_punch";
    private static final Map<String, String> HELD_VARIATIONS = Map.of(
            "ger_stand_punch", "grab_punch",
            "ger_stand_barrage", "grab_barrage",
            HEAVY, "grab_heavy_punch");

    private GerGrabThrowGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "ger_grab_binds")
    public static void grabThrowAndHeavyPunchEachHaveTheirOwnInput(GameTestHelper helper) {
        ControlSchemeTemplate template = GoldExperienceRequiemAddon.GER_STAND.get().makeDefaultControlSchemeTemplate();
        Map<String, Pair<InputMethod, InputBindTemplate>> binds = template.defaultGroup.separateBinds;
        bound(helper, binds, "grab", InputMethod.CLICK, MovesetBuilder.DEFAULT_GRAB_INPUT);
        bound(helper, binds, "heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT);
        bound(helper, binds, "grab_throw", InputMethod.HOLD, MovesetBuilder.DEFAULT_GRAB_THROW_INPUT);
        bound(helper, binds, HEAVY, InputMethod.CLICK, InputKey.RMB);
        bound(helper, binds, "guard", InputMethod.HOLD, InputKey.RMB);
        helper.assertTrue(MovesetBuilder.DEFAULT_GRAB_INPUT == MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT,
                "the grab tap and the charged heavy hold are the two uses of one mapping");
        helper.assertTrue(MovesetBuilder.DEFAULT_GRAB_THROW_INPUT != MovesetBuilder.DEFAULT_GRAB_INPUT,
                "the throw is on the mapping of its own");
        for (var bind : binds.entrySet()) {
            boolean onTheGrabMapping = bind.getValue().getSecond() == MovesetBuilder.DEFAULT_GRAB_INPUT;
            helper.assertTrue(onTheGrabMapping == ("grab".equals(bind.getKey()) || "heavy_charged".equals(bind.getKey())),
                    bind.getKey() + (onTheGrabMapping ? " took" : " left") + " the grab mapping");
        }
        helper.succeed();
    }

    private static void bound(GameTestHelper helper, Map<String, Pair<InputMethod, InputBindTemplate>> binds, String ability,
            InputMethod method, InputBindTemplate input) {
        Pair<InputMethod, InputBindTemplate> bind = binds.get(ability);
        helper.assertTrue(bind != null && bind.getFirst() == method && bind.getSecond() == input,
                ability + " is not bound as " + method + " of " + input + ": " + bind);
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 400, batch = "ger_grab_throw")
    public static void grabHoldsTheTargetAndThrowLetsItGo(GameTestHelper helper) {
        new Sequence(helper, "grab/throw", 300) {
            private Actor actor;
            private ObservedCow cow;
            private int stage;
            private int waited;
            private double fastest;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        actor = scene.actor();
                        cow = scene.cow(scene.origin.add(0, 0, 1.5));
                        actor.stand().setFinisherMeter(0);
                        helper.assertTrue(scene.resolve(actor, HEAVY).ability.name().equals(HEAVY),
                                scene.id + ": with nothing held the plain right click is the heavy punch");
                        scene.pressAction(actor, cow, "grab", "grab", InputMethod.CLICK, GRAB_KEY);
                        AbilityInput.keyRelease(GRAB_KEY, actor.user());
                        stage = 1;
                    }
                    case 1 -> {
                        if (LivingComponentGrab.getEntityGrabbing(cow) == actor.stand()
                                && actor.stand().getCurStandAction() == null) {
                            for (var variation : HELD_VARIATIONS.entrySet()) {
                                String resolved = scene.resolve(actor, variation.getKey()).ability.name();
                                helper.assertTrue(resolved.equals(variation.getValue()),
                                        scene.id + ": holding a target, " + variation.getKey() + " is " + resolved
                                                + ", not " + variation.getValue());
                            }
                            scene.press(actor, cow, "grab_throw", "grab_throw", InputMethod.HOLD, THROW_KEY);
                            AbilityInput.keyRelease(THROW_KEY, actor.user());
                            waited = 0;
                            stage = 2;
                        }
                        else {
                            helper.assertTrue(++waited < 60, scene.id + ": the grab did not take the cow in 60 ticks");
                        }
                    }
                    case 2 -> {
                        fastest = Math.max(fastest, cow.getDeltaMovement().length());
                        if (LivingComponentGrab.getEntityGrabbing(cow) == null) {
                            helper.assertTrue(fastest > 0.2,
                                    scene.id + ": the cow was let go without being thrown, at " + fastest + " blocks a tick");
                            return true;
                        }
                        helper.assertTrue(++waited < 160, scene.id + ": the throw did not let the cow go");
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }
}
