package rotp.addons.stonefree.ability;

import java.util.function.Consumer;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stonefree.StoneFreeAddon;
import rotp.addons.stonefree.ability.StoneFreeActionFixture.Fixture;
import rotp.addons.stonefree.entity.StoneFreeStringEntity;
import rotp.addons.stonefree.entity.StoneFreeStringEntity.Kind;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;

/**
 * The user's grapple starts at their hand and flies to what their crosshair meets. 1.16 flew beside the crosshair's line,
 * under a single block at eye level.
 */
@GameTestHolder("rotp_sf_barrier_review")
@PrefixGameTestTemplate(false)
public final class StoneFreeGrappleAimGameTests {
    /** Above whatever the neighbouring plots build. */
    private static final double HEIGHT = 30.0D;
    private static final int TIMEOUT_TICKS = 120 + GameTestChunkTickets.WAIT_TICKS;

    private StoneFreeGrappleAimGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void oneBlockStraightAboveIsHit(GameTestHelper helper) {
        assertHit(helper, new BlockPos(0, 20, 0));
    }

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void oneBlockAtEyeLevelIsHit(GameTestHelper helper) {
        assertHit(helper, new BlockPos(0, 0, 20));
    }

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void oneBlockOnASlantIsHit(GameTestHelper helper) {
        assertHit(helper, new BlockPos(0, 14, 14));
    }

    // 1.16 OwnerBoundProjectileEntity.moveBoundToOwner: ownerPosition(1.0F, false), the hand of the turned head.
    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void withNothingUnderTheCrosshairItFliesFromTheHeadsHandAlongTheLook(GameTestHelper helper) {
        aimed(helper, new BlockPos(0, 20, 0), false, (fixture, above) -> {
            StoneFreeStringEntity string = StoneFreeGrappleGameTests.find(helper, fixture, Kind.USER_GRAPPLE);
            helper.assertTrue(string != null, "The press threw no grapple string");
            fixture.owner.setXRot(-60.0F);
            fixture.owner.xRotO = -60.0F;
            fixture.owner.yBodyRot = fixture.owner.getYRot();
            fixture.owner.yBodyRotO = fixture.owner.getYRot();
            Vec3 hand = string.getOriginPoint(1.0F);
            fixture.owner.yBodyRot += 60.0F;
            fixture.owner.yBodyRotO += 60.0F;
            string.tick();
            Vec3 flown = string.position().subtract(hand).normalize();
            helper.assertTrue(flown.distanceTo(fixture.owner.getLookAngle()) < 1.0E-4D,
                    "From the hand of the turned head the string flies along " + flown + ", its user looks along "
                            + fixture.owner.getLookAngle());
            StoneFreeActionFixture.succeed(helper, fixture);
        });
    }

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void theUsersStringCatchesTheBeingUnderTheCrosshair(GameTestHelper helper) {
        assertCaught(helper, Kind.USER_GRAPPLE, fixture ->
                StoneFreeGrappleGameTests.click(helper, fixture, StoneFreeAddon.USER_GRAPPLE_ENTITY_NAME));
    }

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void theStandsStringCatchesTheBeingUnderTheCrosshair(GameTestHelper helper) {
        assertCaught(helper, Kind.STAND_GRAPPLE, fixture ->
                StoneFreeGrappleGameTests.holdGrappleFromItsPlace(helper, fixture));
    }

    // The owner, 2026-12-31: a Stand steered from afar looks by its player alone; their body stands level.
    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void theUsersPickFliesForWhatTheSteeredStandLooksAt(GameTestHelper helper) {
        assertSteered(helper, StoneFreeAddon.USER_STRING_PICK_NAME, InputMethod.HOLD, Kind.USER_SPIKE);
    }

    // The sweep swings across the way the pick would fly, and is on it halfway.
    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = TIMEOUT_TICKS,
            batch = "rotp_sf_grapple_aim")
    public static void theUsersSweepSwingsAcrossWhatTheSteeredStandLooksAt(GameTestHelper helper) {
        assertSteered(helper, StoneFreeAddon.USER_STRING_SWEEP_NAME, InputMethod.CLICK, Kind.USER_SWEEP);
    }

    // The user looks south; the Stand two blocks above them looks west at a stone.
    private static void assertSteered(GameTestHelper helper, String move, InputMethod input, Kind kind) {
        aimed(helper, new BlockPos(0, 0, 20), false, fixture -> {
            fixture.stand.setManuallyControlled(true);
            fixture.stand.absMoveTo(fixture.owner.getX(), fixture.owner.getY() + 2.0D, fixture.owner.getZ(), 90.0F, 0.0F);
            fixture.stand.setYHeadRot(90.0F);
            fixture.stand.resetManualOffset();
            fixture.setBlock(helper, BlockPos.containing(fixture.stand.getEyePosition().add(-4.0D, 0.0D, 0.0D)),
                    Blocks.STONE.defaultBlockState());
            StoneFreeGrappleGameTests.press(helper, fixture, move, input);
        }, (fixture, south) -> {
            Vec3 eyes = fixture.stand.getEyePosition();
            Vec3 underTheCrosshair = new AABB(BlockPos.containing(eyes.add(-4.0D, 0.0D, 0.0D)))
                    .clip(eyes, eyes.add(-8.0D, 0.0D, 0.0D)).orElseThrow();
            StoneFreeGrappleGameTests.await(helper, fixture, kind, 20, string -> {
                helper.assertTrue(fixture.stand.isManuallyControlled()
                                && fixture.stand.getEyePosition().distanceTo(eyes) < 1.0E-3D,
                        "Fixture: steered " + fixture.stand.isManuallyControlled() + ", the Stand's eyes went from " + eyes
                                + " to " + fixture.stand.getEyePosition());
                Vec3 hand = string.getOriginPoint(1.0F);
                Vec3 flown = string.position().subtract(hand);
                return flown.length() > 1.0D
                        && flown.normalize().dot(underTheCrosshair.subtract(hand).normalize()) > 0.999D;
            }, string -> {
                AbilityInput.keyRelease(StoneFreeActionFixture.GRAPPLE_KEY, fixture.owner);
                StoneFreeActionFixture.succeed(helper, fixture);
            });
        });
    }

    // A pig is less than half a block to each side of its middle, both hands are further off.
    private static void assertCaught(GameTestHelper helper, Kind kind, Consumer<Fixture> press) {
        aimed(helper, new BlockPos(0, 0, 10), false, press, (fixture, target) -> {
            Pig pig = EntityType.PIG.create(helper.getLevel());
            helper.assertTrue(pig != null, "Fixture: no pig");
            pig.setNoAi(true);
            pig.setNoGravity(true);
            pig.setPos(Vec3.atCenterOf(target).subtract(0.0D, pig.getBbHeight() / 2.0D, 0.0D));
            helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Fixture: could not add the pig");
            fixture.extras.add(pig);
            StoneFreeGrappleGameTests.await(helper, fixture, kind, 12, string -> string.getEntityAttachedTo() == pig,
                    string -> StoneFreeActionFixture.succeed(helper, fixture));
        });
    }

    private static void assertHit(GameTestHelper helper, BlockPos away) {
        aimed(helper, away, true, (fixture, target) ->
                StoneFreeGrappleGameTests.await(helper, fixture, Kind.USER_GRAPPLE, 16,
                        StoneFreeStringEntity::isAttachedToBlock, string -> {
                            string.tick();
                            helper.assertTrue(string.blockPosition().equals(target), "The string holds "
                                    + string.blockPosition() + ", the crosshair was on " + target);
                            StoneFreeActionFixture.succeed(helper, fixture);
                        }));
    }

    private interface Thrown {
        void run(Fixture fixture, BlockPos target);
    }

    private static void aimed(GameTestHelper helper, BlockPos away, boolean placeBlock, Thrown thrown) {
        aimed(helper, away, placeBlock, fixture ->
                StoneFreeGrappleGameTests.click(helper, fixture, StoneFreeAddon.USER_GRAPPLE_NAME), thrown);
    }

    /** The user looks at the middle of the block that far from their eyes, and the grapple's key is pressed. */
    private static void aimed(GameTestHelper helper, BlockPos away, boolean placeBlock, Consumer<Fixture> press,
            Thrown thrown) {
        Fixture fixture = StoneFreeActionFixture.fixture(helper, true);
        fixture.owner.setPos(fixture.home.add(0.0D, HEIGHT, 0.0D));
        BlockPos target = BlockPos.containing(fixture.owner.getEyePosition()).offset(away);
        new GameTestChunkTickets(helper).cover(fixture.home).cover(target).whenTicking(fixture::close, () ->
                StoneFreeActionFixture.later(helper, fixture, fixture.stand.summonLockTicks + 1, () -> {
                    if (placeBlock) {
                        fixture.setBlock(helper, target, Blocks.STONE.defaultBlockState());
                    }
                    fixture.owner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target));
                    press.accept(fixture);
                    thrown.run(fixture, target);
                }));
    }
}
