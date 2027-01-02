package rotp.addons.ger.gametest;

import java.util.Optional;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.type.StandType;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerStandBodyGameTests {
    private GerStandBodyGameTests() {}

    /**
     * Donor GoldExprienceRequiemEntity: the main arm is always the right one. Its 0.35 x 1.05 body with the eye raised
     * by 0.7 is gone since R778: the body is as large as Star Platinum's, as the add-on's 1.2.3 has it.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_stand_body")
    public static void theStandHasAFullBodyAndLeadsWithItsRightArm(GameTestHelper helper) {
        new Body(helper).start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_stand_body_skin")
    public static void theMangaSkinChosenInR774StaysOnUnderItsNewId(GameTestHelper helper) {
        new Sequence(helper, "stand/r774-skin", 40) {
            @Override
            boolean step() {
                ResourceLocation old = GoldExperienceRequiemAddon.id("ger_manga");
                ResourceLocation pack = GoldExperienceRequiemAddon.id("ger_pack");
                assertSkinAfterLogin(GoldExperienceRequiemAddon.GER_STAND.get(), old,
                        GoldExperienceRequiemAddon.id("ger_manga_previous"));
                assertSkinAfterLogin(GoldExperienceRequiemAddon.GER_STAND.get(), pack, pack);
                assertSkinAfterLogin(ModStands.GOLD_EXPERIENCE.get(), old, old);
                return true;
            }

            private void assertSkinAfterLogin(StandType type, ResourceLocation saved, ResourceLocation expected) {
                Actor actor = scene.standUser(scene.origin, 0, type, false);
                actor.power().setSelectedSkin(Optional.of(saved));
                reload(actor);
                scene.premise(actor.power().getSelectedSkin().equals(Optional.of(saved)), "the saved skin was loaded");
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(actor.user()));
                reload(actor);
                helper.assertTrue(actor.power().getSelectedSkin().equals(Optional.of(expected)),
                        scene.id + ": " + type.getId() + " saved with " + saved + " has " + actor.power().getSelectedSkin());
            }

            private void reload(Actor actor) {
                var registries = scene.level.registryAccess();
                actor.power().deserializeNBT(registries, actor.power().serializeNBT(registries));
            }
        }.start();
    }

    private static final class Body extends Sequence {
        private Actor actor;
        private ObservedCow cow;
        private EntityActionInstance punch;
        private int stage;

        Body(GameTestHelper helper) {
            super(helper, "stand/body", 150);
        }

        @Override
        boolean step() {
            switch (stage) {
                case 0 -> {
                    actor = scene.actor(scene.origin, 0, user -> user.setMainArm(HumanoidArm.LEFT));
                    cow = scene.cow(scene.origin.add(0, 0, 1.5));
                    actor.stand().setFinisherMeter(0);
                    EntityDimensions human = ModEntityTypes.STAR_PLATINUM_STAND.get().getDimensions();
                    scene.log("mainArm=" + actor.stand().getMainArm() + " width=" + actor.stand().getBbWidth()
                            + " height=" + actor.stand().getBbHeight() + " eye=" + actor.stand().getEyeHeight());
                    helper.assertTrue(actor.user().getMainArm() == HumanoidArm.LEFT
                                    && actor.stand().getMainArm() == HumanoidArm.RIGHT,
                            scene.id + ": a left-handed user's GER leads with " + actor.stand().getMainArm());
                    helper.assertTrue(Math.abs(actor.stand().getBbWidth() - human.width()) < GerMeleeGameTestScene.EPS
                                    && Math.abs(actor.stand().getBbHeight() - human.height()) < GerMeleeGameTestScene.EPS,
                            scene.id + ": body " + actor.stand().getBbWidth() + " x " + actor.stand().getBbHeight());
                    helper.assertTrue(Math.abs(actor.stand().getEyeHeight() - human.eyeHeight()) < GerMeleeGameTestScene.EPS,
                            scene.id + ": eye height " + actor.stand().getEyeHeight() + ", expected " + human.eyeHeight());
                    stage = 1;
                }
                case 1 -> {
                    punch = scene.pressAction(actor, cow, "ger_stand_punch",
                            "ger_stand_punch", InputMethod.CLICK, GerMeleeGameTestScene.LMB);
                    String clip = ((EntityActionType) actor.power().getAbility("ger_stand_punch"))
                            .getEntityAnim(punch).name();
                    helper.assertTrue(((StandEntityPunch) punch).getPunchingHand() == InteractionHand.MAIN_HAND
                                    && "punch".equals(clip),
                            scene.id + ": the first punch plays " + clip);
                    return true;
                }
                default -> throw new IllegalStateException();
            }
            return false;
        }
    }
}
