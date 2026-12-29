package rotp.addons.cream;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.cream.entity.CreamEntity;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;

@GameTestHolder(CreamAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreamSpinTests {
    private CreamSpinTests() {}

    @GameTest(templateNamespace = CreamAddon.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void ballSwallowsNailsAndBlocksOnlyNewSpin(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded(CreamAddon.TUSK_ID), "Tusk is missing from the test server");
        WithTusk.checkBall(helper);
        helper.succeed();
    }

    private static final class WithTusk {
        static void checkBall(GameTestHelper helper) {
            var context = CreamMeleeGameTests.prepareCream(helper, "spin");
            var owner = context.owner();
            var shooter = context.target();
            var cream = (CreamEntity) context.stand();
            var nail = new NailEntity(shooter, helper.getLevel());
            try {
                cream.beginVoidMode(CreamEntity.VoidMode.BALL);
                nail.setPos(owner.getEyePosition().add(0, 0, 1));
                nail.shoot(0, 0, -1, 1.0F, 0.0F);
                helper.assertTrue(helper.getLevel().addFreshEntity(nail) && !nail.isRemoved(),
                        "The ordinary nail did not enter the level");
                cream.tick();
                helper.assertTrue(nail.getRemovalReason() == Entity.RemovalReason.DISCARDED,
                        "The ball did not swallow the incoming nail");

                InfiniteSpinEffect.applyNail(cream, shooter, true);
                helper.assertTrue(!TuskSpinApi.isInfiniteSpinning(owner) && !TuskSpinApi.isInfiniteSpinning(cream),
                        "A hit on Cream reached the user inside the ball");
                cream.beginVoidMode(CreamEntity.VoidMode.DASH);
                InfiniteSpinEffect.applyNail(cream, shooter, true);
                helper.assertTrue(CreamEntity.voidModeOf(owner) == CreamEntity.VoidMode.DASH
                        && !TuskSpinApi.isInfiniteSpinning(owner), "A hit on Cream reached the user inside the dashing ball");
                cream.endVoidMode(false);
                InfiniteSpinEffect.applyNail(cream, shooter, true);
                helper.assertTrue(TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(owner),
                        "The same hit outside the ball did not start the rotation");

                cream.beginVoidMode(CreamEntity.VoidMode.BALL);
                cream.tick();
                helper.assertTrue(InfiniteSpinEffect.appliedBy(owner, shooter.getUUID()),
                        "Entering the ball lost the existing rotation");
                CreamAddon.CREAM.get().forceUnsummon(owner, context.power());
                helper.assertTrue(cream.isRemoved() && CreamEntity.voidModeOf(owner) == CreamEntity.VoidMode.BALL,
                        "The recall did not leave the user in the ball");
                helper.assertTrue(InfiniteSpinEffect.appliedBy(owner, shooter.getUUID()),
                        "Recalling Cream lost the existing rotation");
                // A second hit would reverse the rotation if it reached the user.
                InfiniteSpinEffect.applyNail(owner, shooter, true);
                cream.endVoidMode(false);
                helper.assertTrue(TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(owner),
                        "The rotation did not survive a sheltered hit and leaving the ball");
            }
            finally {
                nail.discard();
                TuskSpinApi.clearInfiniteSpin(owner);
                cream.endVoidMode(false);
                CreamMeleeGameTests.cleanup(context, "Cream spin GameTest done");
            }
        }
    }
}
