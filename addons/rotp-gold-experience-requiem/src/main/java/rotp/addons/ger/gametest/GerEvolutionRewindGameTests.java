package rotp.addons.ger.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerEvolutionRewindGameTests {
    private static final ResourceLocation OTHER = GoldExperienceRequiemAddon.id("test");

    private GerEvolutionRewindGameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 400,
            batch = "ger_evolution_mandom")
    public static void aRewindToBeforeTheArrowLetsGoldExperienceGoWithWhatItHeld(GameTestHelper helper) {
        new Sequence(helper, "evolution/mandom", GerRtzOthersRewindGameTests.NOTED_TICKS + 80) {
            private final ItemStack arrow = new ItemStack(ModItems.STAND_ARROW_BEETLE.get());
            private final ItemStack held = new ItemStack(Items.DIAMOND);
            private Actor mandom;
            private Actor ge;
            private int pressedAt;
            private int rewoundAt;
            private boolean recalling;

            @Override
            boolean step() {
                if (ge == null) {
                    mandom = scene.listedStandUser(scene.origin.add(3, 0, 0),
                            JojoRegistries.DEFAULT_STANDS_REG.get(GerRtzOthersRewindGameTests.MANDOM));
                    ge = scene.listedStandUser(scene.origin, ModStands.GOLD_EXPERIENCE.get());
                    ge.user().setItemInHand(InteractionHand.MAIN_HAND, arrow.copy());
                    ge.stand().setItemInHand(InteractionHand.MAIN_HAND, held.copy());
                    scene.premise(StandHeldItemLocks.lock(ge.stand(), InteractionHand.OFF_HAND, OTHER),
                            "the other hand belongs to another owner");
                    scene.listen(RewindAppliedEvent.class, event -> {
                        if (event.getRewinder() == mandom.user()) {
                            rewoundAt = tick;
                        }
                    });
                    return false;
                }
                if (recalling) {
                    return summonAgain();
                }
                ge.user().doTick();
                if (tick <= GerRtzOthersRewindGameTests.NOTED_TICKS) {
                    return false;
                }
                var state = GoldExperienceRequiemAddon.playerState(ge.user());
                if (pressedAt == 0) {
                    if (tick == GerRtzOthersRewindGameTests.NOTED_TICKS + 1) {
                        GerFlightGameTests.useArrow(helper, scene, ge);
                        return false;
                    }
                    if (state.evolutionElapsed() < GerEvolutionTimeline.WINDUP) {
                        return false;
                    }
                    scene.premise(!ge.stand().offsetFromUser.isIdle()
                                    && StandHeldItemLocks.isLocked(ge.stand(), InteractionHand.MAIN_HAND)
                                    && ItemStack.matches(ge.stand().getMainHandItem(), arrow),
                            "Gold Experience has stepped forward with the locked arrow");
                    scene.press(mandom, null, GerRtzOthersRewindGameTests.TIME_REWIND,
                            GerRtzOthersRewindGameTests.TIME_REWIND, InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    pressedAt = tick;
                    return false;
                }
                if (rewoundAt == 0) {
                    helper.assertTrue(tick - pressedAt < GerRtzOthersRewindGameTests.PATIENCE_TICKS,
                            scene.id + ": Mandom's rewind does not come");
                    return false;
                }
                StandPower power = StandPower.get(ge.user());
                StandEntity stand = power.getSummonedStandEntity();
                scene.premise(stand == ge.stand() && !state.isEvolving(), "the rewind left Gold Experience out before evolution");
                boolean locked = StandHeldItemLocks.isLocked(stand, InteractionHand.MAIN_HAND);
                helper.assertTrue(!locked && stand.offsetFromUser.isIdle() && ItemStack.matches(stand.getMainHandItem(), held),
                        scene.id + ": after rewind locked " + locked + ", idle " + stand.offsetFromUser.isIdle()
                                + ", holding " + stand.getMainHandItem());
                helper.assertTrue(OTHER.equals(StandHeldItemLocks.owner(stand, InteractionHand.OFF_HAND)),
                        scene.id + ": the other hand lost its lock");
                requireOneArrow(stand);
                ge.type().onUserSummonCommand(ge.user(), power);
                recalling = true;
                return false;
            }

            private boolean summonAgain() {
                StandPower power = StandPower.get(ge.user());
                if (power.isSummoned()) {
                    ge.user().doTick();
                    return false;
                }
                ge.type().onUserSummonCommand(ge.user(), power);
                StandEntity stand = power.getSummonedStandEntity();
                helper.assertTrue(stand != null && stand != ge.stand(), scene.id + ": Gold Experience did not come back");
                scene.actors.set(scene.actors.indexOf(ge), new Actor(ge.user(), power, ge.type(), stand,
                        ge.standSounds(), ge.chunkBatches(), ge.received()));
                scene.owned.add(stand);
                var drops = scene.level.getEntitiesOfClass(ItemEntity.class, ge.user().getBoundingBox().inflate(8),
                        item -> item.getItem().is(held.getItem()));
                scene.owned.addAll(drops);
                helper.assertTrue(drops.size() == 1 && ItemStack.matches(drops.getFirst().getItem(), held)
                                && ge.user().getInventory().countItem(held.getItem()) == 0
                                && stand.getMainHandItem().isEmpty() && stand.getOffhandItem().isEmpty(),
                        scene.id + ": recall must leave the diamond on the ground exactly once");
                requireOneArrow(stand);
                GerFlightGameTests.useArrow(helper, scene, ge);
                helper.assertTrue(GoldExperienceRequiemAddon.playerState(ge.user()).isEvolving()
                                && ge.user().getMainHandItem().isEmpty() && ItemStack.matches(stand.getMainHandItem(), arrow)
                                && StandHeldItemLocks.isLocked(stand, InteractionHand.MAIN_HAND),
                        scene.id + ": the restored arrow must start evolution again");
                return true;
            }

            private void requireOneArrow(StandEntity stand) {
                var state = GoldExperienceRequiemAddon.playerState(ge.user());
                helper.assertTrue(ItemStack.matches(ge.user().getMainHandItem(), arrow)
                                && ge.user().getInventory().countItem(arrow.getItem()) == 1
                                && !stand.getMainHandItem().is(arrow.getItem()) && !stand.getOffhandItem().is(arrow.getItem())
                                && state.peekEvolutionArrow().isEmpty() && !state.hasEmbeddedArrow()
                                && scene.level.getEntitiesOfClass(ItemEntity.class, ge.user().getBoundingBox().inflate(8),
                                        item -> item.getItem().is(arrow.getItem())).isEmpty(),
                        scene.id + ": exactly one arrow must be back in the user's hand");
            }
        }.start();
    }
}
