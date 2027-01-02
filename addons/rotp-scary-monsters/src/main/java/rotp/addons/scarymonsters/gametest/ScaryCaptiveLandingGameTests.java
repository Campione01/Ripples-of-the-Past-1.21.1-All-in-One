package rotp.addons.scarymonsters.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryCaptiveLandingGameTests {
    private static final short KEY = 7;

    private ScaryCaptiveLandingGameTests() {}

    @GameTest(template = "empty", batch = "scary_captive_roof", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 40)
    public static void revertingTheCaptiveUnderALowRoofLeavesRoomToStand(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "RoofOwner")) {
                BlockPos at = f.owner.blockPosition().south(4);
                Vec3 feet = Vec3.atBottomCenterOf(at);
                var oldFloor = f.level.getBlockState(at.below());
                var oldRoof = f.level.getBlockState(at.above(2));
                try {
                    f.level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
                    f.level.setBlockAndUpdate(at.above(2), Blocks.STONE.defaultBlockState());
                    var captive = f.player("RoofCaptive", feet);
                    float health = captive.getHealth();
                    var kind = DinosaurKinds.get(false, DinosaurKinds.id("pachycephalosaurus"));
                    ScaryMonstersService.convert(f.owner.getUUID(), captive, kind);
                    var dinosaur = ScaryMakeDinosaurGameTests.onlyDinosaur(f);
                    h.assertTrue(captive.getVehicle() == dinosaur && PlayerVessels.isBound(captive)
                                    && f.level.noCollision(dinosaur, dinosaur.getBoundingBox())
                                    && !f.level.noCollision(captive, captive.getDimensions(Pose.STANDING)
                                            .makeBoundingBox(feet.add(0, 1, 0))),
                            "The low roof must fit the vessel and block the captive's raised position");
                    ScaryMakeDinosaurGameTests.aim(f, dinosaur.getBoundingBox().getCenter());
                    f.stand.summonLockTicks = 0;
                    f.power.setStamina(f.power.getMaxStamina());
                    ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.keyPress(KEY, 1, f.owner,
                            f.power.getAbility("dinosaurify_revert"), InputEventType.PRESS_HOLD, 0));
                    var actions = LivingComponentAction.getComponent(f.stand);
                    for (int i = 0; i < 12 && !dinosaur.isRemoved(); i++) actions.tick();
                    ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.releaseHold(KEY, 1));
                    h.assertTrue(dinosaur.isRemoved() && !PlayerVessels.isBound(captive) && !captive.isPassenger()
                                    && captive.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                                    && f.level.getBlockState(at.below()).is(Blocks.STONE) && captive.position().equals(feet)
                                    && f.level.noCollision(captive, captive.getDimensions(Pose.STANDING)
                                            .makeBoundingBox(captive.position()))
                                    && captive.isAlive() && captive.getHealth() == health,
                            "Revert did not release the captive unharmed below the roof: " + captive.position());
                }
                finally {
                    f.level.setBlockAndUpdate(at.above(2), oldRoof);
                    f.level.setBlockAndUpdate(at.below(), oldFloor);
                }
            }
            h.succeed();
        });
    }
}
