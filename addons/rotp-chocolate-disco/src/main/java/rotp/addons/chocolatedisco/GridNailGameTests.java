package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.*;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class GridNailGameTests {
    private GridNailGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void goldenNailFallsOnTheSelectedCell(GameTestHelper test) {
        test.assertTrue(ModList.get().isLoaded("rotp_t"), "Missing Tusk for the nail test");
        GoldenNail.redirect(test);
        test.succeed();
    }

    private static final class GoldenNail {
        static void redirect(GameTestHelper test) {
            var board = ChocolateDiscoGameTests.board(test);
            var grid = board.grid();
            var target = test.spawnWithNoFreeWill(EntityType.VILLAGER, 6, 2, 6);
            board.click(TRACK);
            test.assertTrue(grid.trackedId() == target.getId(), "The board missed the target");
            int destination = grid.cellAt(target.blockPosition());
            target.setPos(grid.above(destination).add(0, -3, 0));
            var shooter = test.makeMockPlayer(GameType.SURVIVAL);
            var power = PowerClass.STAND.attachGet(shooter);
            shooter.setPos(board.user().position().add(4, 0, 0));
            shooter.setYRot(90);
            power.setStand(TuskAddon.TUSK.get());
            TuskAddon.state(shooter).restoreActForMigration(TuskAddon.ACT_4);
            var nail = new NailEntity(shooter, board.level());
            try {
                nail.setPos(board.user().position().add(3, 1, 0));
                nail.setPointShot(true);
                nail.setChargeTicks(Act2Nails.FULL_CHARGE);
                nail.setInfiniteNail(true, true);
                float speed = Act2Nails.speed(Act2Nails.FULL_CHARGE);
                nail.shoot(-1, 0, 0, speed, 0);
                test.assertTrue(board.level().addFreshEntity(nail), "Could not fire the nail");
                int source = grid.cellAt(nail.blockPosition());
                grid.tick();
                test.assertTrue(source != destination && grid.sourceCell() == source && grid.flashCell() == destination
                        && nail.position().subtract(target.position()).horizontalDistanceSqr() < 1.0E-8
                        && nail.getY() > target.getBoundingBox().maxY
                        && nail.getDeltaMovement().distanceToSqr(new Vec3(0, -speed, 0)) < 1.0E-8,
                        "The incoming nail did not drop over the selected cell at its original speed");
                test.assertTrue(!nail.isRemoved() && nail.getOwner() == shooter && nail.isInfiniteNail()
                        && nail.carrierGolden() && nail.isGolden(), "Redirection changed the shooter or the charge");
                nail.tick();
                test.assertTrue(InfiniteSpinEffect.appliedBy(target, shooter.getUUID())
                        && TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(target)
                        && !TuskSpinApi.isInfiniteSpinning(board.user()), "The redirected nail lost its Golden Spin");
                InfiniteSpinEffect.applyNail(board.user(), shooter, true);
                test.assertTrue(TuskSpinApi.isInfiniteSpinning(board.user()), "The wearer was not spinning");
                board.click(DEFLECT);
                test.assertTrue(TuskSpinApi.isInfiniteSpinning(target) && TuskSpinApi.isInfiniteSpinning(board.user()),
                        "Deflection cleared an earlier hit");
            } finally {
                if (!nail.isRemoved()) nail.discard();
                TuskSpinApi.clearInfiniteSpin(target);
                TuskSpinApi.clearInfiniteSpin(board.user());
                power.setStand(null);
                shooter.discard();
            }
        }
    }
}
