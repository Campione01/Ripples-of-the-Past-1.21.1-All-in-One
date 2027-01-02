package rotp.addons.ger.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.gametest.GerEvolutionSequenceGameTests.Evolution;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerEvolutionPullBackGameTests {
    private GerEvolutionPullBackGameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 40,
            batch = "ger_evolution_player_only")
    public static void pullingBackOnlyThePlayerTakesTheDisplayArrowAway(GameTestHelper helper) {
        pullBack(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 40,
            batch = "ger_evolution_outside")
    public static void aUserRewoundOutsideTheRegionAlsoFreesTheHand(GameTestHelper helper) {
        pullBack(helper, true);
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + GerEvolutionTimeline.TOTAL + 100,
            batch = "ger_evolution_pull_back_running")
    public static void pullingBackIntoEvolutionDoesNotDisplaceTheDisplayArrow(GameTestHelper helper) {
        new Evolution(helper, "evolution/pull-back-running") {
            private final ItemStack diamond = new ItemStack(Items.DIAMOND);

            @Override
            void beforeStart() {
                scene.premise(actor.type().summon(user, actor.power()), "Gold Experience is summoned");
                actor.power().getSummonedStandEntity().setItemInHand(InteractionHand.MAIN_HAND, diamond.copy());
            }

            @Override
            boolean check() {
                if (elapsed == 0) {
                    scene.premise(ItemStack.matches(goldExperience.getOffhandItem(), diamond)
                                    && StandHeldItemLocks.isLocked(goldExperience, hand),
                            "the first lock displaced the diamond to the other hand");
                    var registry = scene.level.registryAccess();
                    var during = state.serializeNBT(registry);
                    advance();
                    state.deserializeNBT(registry, during);
                    elapsed = state.evolutionElapsed();
                    scene.premise(state.isEvolving() && state.evolutionHand() == null
                                    && ItemStack.matches(goldExperience.getItemInHand(hand), arrow),
                            "the player went back into evolution while the Stand kept the display arrow");
                }
                advance();
                if (elapsed == 1) {
                    require(state.evolutionHand() == hand && StandHeldItemLocks.isLocked(goldExperience, hand)
                                    && ItemStack.matches(goldExperience.getItemInHand(hand), arrow)
                                    && ItemStack.matches(state.peekEvolutionArrow(), arrow)
                                    && ItemStack.matches(goldExperience.getOffhandItem(), diamond)
                                    && user.getInventory().countItem(Items.DIAMOND) == 0
                                    && inventoryArrows() == 0 && arrowDrops().isEmpty(),
                            "relocking must keep one display arrow and the displaced diamond without giving an arrow away");
                }
                if (elapsed == GerEvolutionTimeline.SHATTER) {
                    unlockedAndEmpty(goldExperience, hand);
                    var drops = scene.level.getEntitiesOfClass(ItemEntity.class, user.getBoundingBox().inflate(8),
                            item -> item.getItem().is(Items.DIAMOND));
                    scene.owned.addAll(drops);
                    require(drops.size() == 1 && ItemStack.matches(drops.getFirst().getItem(), diamond)
                                    && user.getInventory().countItem(Items.DIAMOND) == 0,
                            "Gold Experience must leave the diamond behind exactly once");
                }
                if (elapsed == GerEvolutionTimeline.TOTAL) {
                    completed(true);
                    require(state.hasEmbeddedArrow(), "the arrow must be embedded in Requiem");
                    noArrow();
                    return true;
                }
                return false;
            }
        }.start();
    }

    private static void pullBack(GameTestHelper helper, boolean outside) {
        new Sequence(helper, outside ? "evolution/outside" : "evolution/player-only", 40) {
            @Override
            boolean step() {
                Actor ge = GerFlightGameTests.evolver(scene);
                var user = ge.user();
                var state = GoldExperienceRequiemAddon.playerState(user);
                var before = state.serializeNBT(scene.level.registryAccess());
                var inventory = user.getInventory().save(new ListTag());
                ItemStack arrow = user.getMainHandItem().copy();
                var start = user.position();
                if (outside) {
                    user.teleportTo(scene.level, start.x + 6, start.y, start.z, 0, 0);
                }
                var region = user.getBoundingBox().inflate(2);
                GerFlightGameTests.useArrow(helper, scene, ge);
                StandEntity stand = ge.power().getSummonedStandEntity();
                scene.premise(user.getMainHandItem().isEmpty() && StandHeldItemLocks.isLocked(stand, InteractionHand.MAIN_HAND)
                                && ItemStack.matches(stand.getMainHandItem(), arrow),
                        "the Stand holds the display copy");

                // Only the player goes back. A pull-back without a region posts no rewind event.
                user.getInventory().load(inventory);
                state.deserializeNBT(scene.level.registryAccess(), before);
                if (outside) {
                    user.teleportTo(scene.level, start.x, start.y, start.z, 0, 0);
                    scene.premise(!region.intersects(user.getBoundingBox()), "the player returned outside the region");
                    RewindAppliedEvent.post(null, scene.level, scene.level.getGameTime() - 1, region,
                            GoldExperienceRequiemAddon.id("test"));
                }
                user.doTick();
                helper.assertTrue(!StandHeldItemLocks.isLocked(stand, InteractionHand.MAIN_HAND)
                                && stand.getMainHandItem().isEmpty() && stand.getOffhandItem().isEmpty(),
                        "The player's tick must remove the display arrow and free the hand");
                helper.assertTrue(ItemStack.matches(user.getMainHandItem(), arrow)
                                && user.getInventory().countItem(arrow.getItem()) == 1
                                && state.peekEvolutionArrow().isEmpty() && !state.hasEmbeddedArrow()
                                && scene.level.getEntitiesOfClass(ItemEntity.class, user.getBoundingBox().inflate(8),
                                        item -> item.getItem().is(arrow.getItem())).isEmpty(),
                        "Only the restored arrow belongs to the player");
                return true;
            }
        }.start();
    }
}
