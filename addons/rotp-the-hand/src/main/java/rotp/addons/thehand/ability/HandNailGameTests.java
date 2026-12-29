package rotp.addons.thehand.ability;

import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thehand.TheHandAddon;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheHandAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HandNailGameTests {
    private HandNailGameTests() {}

    @GameTest(template = "empty", batch = "the_hand_nails", timeoutTicks = GameTestChunkTickets.WAIT_TICKS)
    public static void sweepInterceptsNailsAndHolesButCannotUndoAHit(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_t"), "The sweep test needs Tusk");
        var hand = TheHandGameTests.prepareTheHand(helper);
        TheHandGameTests.onceStandTicks(helper, hand, () -> {
            try {
                Shots.test(helper, hand);
            } finally {
                hand.power().setStand(null);
                hand.owner().discard();
            }
            helper.succeed();
        });
    }

    private static final class Shots {
        static void test(GameTestHelper helper, TheHandGameTests.TestContext hand) {
            var level = helper.getLevel();
            var support = hand.stand().blockPosition().below();
            var previous = level.getBlockState(support);
            var shooter = TheHandGameTests.makeServerPlayer(helper);
            var power = StandPower.get(shooter);
            try {
                power.setStand(TuskAddon.TUSK.get());
                TuskAddon.state(shooter).restoreActForMigration(TuskAddon.ACT_4);
                helper.assertTrue(TuskAddon.TUSK.get().summon(shooter, power), "Could not summon Tusk");
                var rider = (TuskEntity) power.getSummonedStandEntity();
                helper.assertTrue(rider.getAct() == TuskAddon.ACT_4 && rider.isAddedToLevel(),
                        "The shooter needs a summoned ACT4");
                InfiniteSpinEffect.applyNail(hand.owner(), shooter, true);
                helper.assertTrue(TuskSpinApi.isInfiniteSpinning(hand.owner()), "The earlier nail did not take effect");

                level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
                var hit = new BlockHitResult(Vec3.atBottomCenterOf(support.above()), Direction.UP, support, false);
                var free = new NailHoleEntity(shooter, hit, false);
                free.setAct3();
                var infinite = new NailHoleEntity(shooter, hit, true);
                infinite.setAct4(true);
                Vec3 near = hand.stand().getEyePosition();
                var plain = nail(shooter, near, false);
                var spinning = nail(shooter, near, true);
                var distant = nail(shooter, near.add(0, hand.stand().getEffectiveRange() + 4, 0), false);
                try {
                    helper.assertTrue(level.addFreshEntity(plain) && level.addFreshEntity(spinning)
                                    && level.addFreshEntity(distant) && level.addFreshEntity(free),
                            "Could not place the nails and unoccupied hole");
                    rider.attachNailCarrier(spinning);
                    helper.assertTrue(rider.carriesNail(spinning), "ACT4 did not ride its nail");
                    TheHandCombat.eraseSweep(hand.stand(), 1.0F, 0);
                    helper.assertTrue(plain.isRemoved() && spinning.isRemoved() && free.isRemoved()
                                    && !rider.isNailAssaultBusy(),
                            "Erase missed a nail, the free ACT3 hole or the release of ACT4");

                    helper.assertTrue(level.addFreshEntity(infinite), "Could not place the infinite hole");
                    rider.attachNailCarrier(infinite);
                    helper.assertTrue(rider.carriesNail(infinite), "ACT4 did not ride its hole");
                    TheHandCombat.eraseSweep(hand.stand(), 1.0F, 1);
                    helper.assertTrue(infinite.isRemoved() && !rider.isNailAssaultBusy() && rider.isAlive(),
                            "The barrage must erase the infinite hole and release its rider");
                    helper.assertTrue(!distant.isRemoved(), "A sweep erased a nail beyond its reach");
                    helper.assertTrue(TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(hand.owner())
                                    && hand.owner().hasEffect(TuskAddon.INFINITE_SPIN),
                            "A sweep removed the earlier hit's rotation");
                } finally {
                    plain.discard();
                    spinning.discard();
                    distant.discard();
                    free.discard();
                    infinite.discard();
                }
            } finally {
                TuskSpinApi.clearInfiniteSpin(hand.owner());
                power.setStand(null);
                shooter.discard();
                level.setBlockAndUpdate(support, previous);
            }
        }

        private static NailEntity nail(ServerPlayer shooter, Vec3 position, boolean infinite) {
            var nail = new NailEntity(shooter, shooter.level());
            nail.setPos(position);
            nail.setInfiniteNail(infinite, infinite);
            nail.shoot(0, 0, 1, 1.0F, 0.0F);
            return nail;
        }
    }
}
