package rotp.addons.ger.gametest;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzPlayerStateGameTests {
    private GerRtzPlayerStateGameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 150,
            batch = "ger_rtz_arrow_moves")
    public static void theUserKeepsTheArrowThatWentThroughTheirStandSinceAndHasItOnce(GameTestHelper helper) {
        new Sequence(helper, "rtz/arrow-moves", 100) {
            private Actor owner;
            private GerRtzUses uses;
            private boolean evolvedAnew;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    ItemStack ejected = new ItemStack(ModItems.STAND_ARROW_BEETLE.get());
                    ejected.set(DataComponents.CUSTOM_NAME, Component.literal("ejected"));
                    state().embedArrow(ejected);
                    owner.user().getInventory().setItem(0, new ItemStack(ModItems.STAND_ARROW_BEETLE.get()));
                    return false;
                }
                if (!evolvedAnew) {
                    if (uses.begun()) {
                        evolvedAnew = true;
                        // Ejected and lost, then evolved with the other Arrow.
                        scene.premise(state().takeEmbeddedArrow().has(DataComponents.CUSTOM_NAME),
                                "the first Arrow ejected");
                        state().embedArrow(owner.user().getInventory().removeItem(0, 1));
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                int inTheBag = owner.user().getInventory().countItem(ModItems.STAND_ARROW_BEETLE.get());
                scene.premise(state().hasEmbeddedArrow(), "the Stand has an Arrow after the zero");
                helper.assertTrue(!state().takeEmbeddedArrow().has(DataComponents.CUSTOM_NAME) && inTheBag == 0,
                        "Return to Zero gave the user back an Arrow they have in the Stand: " + inTheBag
                                + " in the bag");
                return true;
            }

            private GerPlayerState state() {
                return GoldExperienceRequiemAddon.playerState(owner.user());
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 150,
            batch = "ger_rtz_lost_power")
    public static void aPowerLostSinceComesBackBesideTheOneThatIsLeft(GameTestHelper helper) {
        new Sequence(helper, "rtz/lost-power", 100) {
            private static final float BREATHING = 52.5F;
            private Actor owner;
            private GerRtzUses uses;
            private boolean lost;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    power().setPowerType(ModPlayerPowers.HAMON.get());
                    hamon().setBreathingLevel(BREATHING);
                    power().setPowerType(ModPlayerPowers.VAMPIRISM.get());
                    return false;
                }
                if (!lost) {
                    if (uses.begun()) {
                        lost = true;
                        scene.premise(power().takePower(ModPlayerPowers.HAMON.get())
                                && power().givePower(ModPlayerPowers.PILLAR_MAN.get()), "Hamon lost and a Pillar Man's body got");
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                helper.assertTrue(power().holds(ModPlayerPowers.HAMON) && hamon().getBreathingLevel() == BREATHING,
                        "Return to Zero did not give the lost Hamon back as it was: " + power().heldTypes());
                helper.assertTrue(power().getPowerType() == ModPlayerPowers.VAMPIRISM.get()
                                && power().holds(ModPlayerPowers.PILLAR_MAN) && power().heldTypes().size() == 3,
                        "the powers held now did not stay as they were: " + power().getPowerType() + " of " + power().heldTypes());
                return true;
            }

            private PlayerPower power() {
                return PowerClass.PLAYER_POWER.attachGet(owner.user());
            }

            private HamonData hamon() {
                return PlayerPower.getPowerData(owner.user(), ModPlayerPowers.HAMON).orElseThrow();
            }
        }.start();
    }

    /** What it came of is not lost but has become this body. */
    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 150,
            batch = "ger_rtz_became_ultimate")
    public static void whoHasBecomeTheUltimateSinceIsNoPillarManAgain(GameTestHelper helper) {
        var ultimate = PlayerPowerType.fromId(ResourceLocation.parse("rotp_ul:ultimate_lifeform"));
        helper.assertTrue(ultimate != null, "The Ultimate Lifeform's add-on is not on this server");
        new Sequence(helper, "rtz/became-ultimate", 100) {
            private Actor owner;
            private GerRtzUses uses;
            private boolean changed;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    power().setPowerType(ModPlayerPowers.HAMON.get());
                    power().setPowerType(ModPlayerPowers.PILLAR_MAN.get());
                    return false;
                }
                if (!changed) {
                    if (uses.begun()) {
                        changed = true;
                        scene.premise(power().replacePower(ModPlayerPowers.PILLAR_MAN.get(), ultimate), "the Pillar Man became the Ultimate");
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                helper.assertTrue(power().getPowerType() == ultimate && power().holds(ModPlayerPowers.HAMON)
                        && power().heldTypes().size() == 2, "Return to Zero left " + power().getPowerType() + " of " + power().heldTypes());
                return true;
            }

            private PlayerPower power() {
                return PowerClass.PLAYER_POWER.attachGet(owner.user());
            }
        }.start();
    }
}
