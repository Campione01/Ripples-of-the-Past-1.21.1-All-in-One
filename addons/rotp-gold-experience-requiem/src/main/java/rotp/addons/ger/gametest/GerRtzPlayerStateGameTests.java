package rotp.addons.ger.gametest;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.init.ModItems;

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
}
