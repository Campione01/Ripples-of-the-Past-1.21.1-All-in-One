package rotp.addons.tusk.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.network.TuskHoleInputPayload;
import rotp.addons.tusk.network.TuskRecallVisualPayload;
import rotp.addons.tusk.state.HoleControl;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskHoleGameTests {
    private static final String HOLE_CONTROL = "tusk_hole_control";
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);

    private TuskHoleGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b2_h1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act3HoleControlMovesTheUserIntoTheHole(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act3OnStone(helper, "TuskControl");
            var hole = floorHole(helper, fixture, 0, 5, true);
            var control = startControl(helper, fixture, hole);
            var body = control.projection();
            helper.assertTrue(body != null && body.owner() == fixture.owner && body.hole() == hole,
                    "Hole control must project the user into the selected hole");

            Vec3 before = hole.position();
            sendInput(fixture, new Vec3(1, 0, 0), false);
            fixture.tickPlayer();
            helper.assertTrue(control.active() && hole.getSurfaceNormal() == Direction.UP,
                    "Movement must keep control of the floor hole");
            Vec3 after = hole.position();
            helper.assertTrue(after.x > before.x + 0.05 && Math.abs(after.y - before.y) < 0.08,
                    "Hole input did not move the controlled hole across the stone: " + before + " -> " + after);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_h2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void holeEnterBeneathStartsControlOfANewHole(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act3OnStone(helper, "TuskEnter");
            helper.assertTrue(HOLE_CONTROL.equals(TuskNailGameTests.hotbarClick(fixture, HOLE_CONTROL)),
                    "The unmodified wheel slot did not select hole control");
            StandManualInput.setServerVariationKey(fixture.owner, true);
            try {
                String variation = TuskNailGameTests.hotbarClick(fixture, HOLE_CONTROL);
                helper.assertTrue("tusk_hole_enter".equals(variation),
                        "The Variation key did not select hole entry");
                TuskNailGameTests.click(fixture, variation);
            } finally {
                StandManualInput.setServerVariationKey(fixture.owner, false);
            }

            var control = TuskAddon.state(fixture.owner).holes();
            helper.assertTrue(control.active() && control.selfEntry() && control.hole() != null,
                    "Hole entry failed to start control of a new hole");
            helper.assertTrue(holes(fixture).stream().anyMatch(hole -> hole.isEntryHole()
                            && hole.position().distanceToSqr(fixture.feet) < 0.3),
                    "Hole entry did not create an entry hole beneath the player");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_h3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void holeControlEndsBeyondItsRange(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act3OnStone(helper, "TuskHoleRange");
            var hole = floorHole(helper, fixture, 0, 5, true);
            var control = startControl(helper, fixture, hole);
            Vec3 far = fixture.feet.add(66, 0, 0);
            fixture.owner.teleportTo(far.x, far.y, far.z);
            helper.assertTrue(fixture.owner.position().distanceTo(fixture.feet) >= 66,
                    "The mock player did not teleport out of range");
            fixture.tickPlayer();
            helper.assertTrue(!control.active() && !hole.isControlled(),
                    "ACT3 remained in control after its user teleported 66 blocks away");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_h4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void holeMarkLocksATargetAndHolesPursueIt(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskNailGameTests.summon(helper, "TuskMark", 1, 1);
            TuskNailGameTests.stoneFloor(fixture, -2, 4, -1, 11);
            var hole = floorHole(helper, fixture, 0, 3, false);
            var target = fixture.spawnStillZombie(fixture.feet.add(0, 0, 9));
            double before = hole.position().distanceTo(target.position());

            TuskNailGameTests.resolved(fixture, "tusk_hole_mark");
            TuskNailGameTests.click(fixture, "tusk_hole_mark");
            var mark = TuskAddon.state(fixture.owner).holeMark();
            helper.assertTrue(mark.target() == target, "The mark did not lock the zombie in the user's aim");
            fixture.spawnStillZombie(fixture.feet.add(2, 0, 2));

            long deadline = helper.getTick() + 200;
            helper.succeedWhen(() -> {
                double after = hole.position().distanceTo(target.position());
                helper.assertTrue(helper.getTick() <= deadline && after <= before - 3,
                        "The hole did not approach the marked zombie by three blocks within 200 ticks, distance " + after);
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_h5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void holeRecallWarpsTheUserToTheHole(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act3OnStone(helper, "TuskRecall");
            var hole = floorHole(helper, fixture, 0, 10, true);
            var control = startControl(helper, fixture, hole);

            // The first jump edge enters the hole fully. Release and press again to request the self-warp.
            boolean[] entered = {false};
            boolean[] released = {false};
            boolean[] requestedWarp = {false};
            for (int tick = 1; tick <= 60; tick++) {
                helper.runAfterDelay(tick, () -> {
                    if (!control.active()) {
                        return;
                    }
                    if (control.ready() && !entered[0]) {
                        sendInput(fixture, Vec3.ZERO, true);
                        entered[0] = true;
                    } else if (control.stage() == 2 && !released[0]) {
                        sendInput(fixture, Vec3.ZERO, false);
                        released[0] = true;
                    } else if (released[0] && !requestedWarp[0]) {
                        sendInput(fixture, Vec3.ZERO, true);
                        requestedWarp[0] = true;
                    }
                    fixture.tickPlayer();
                });
            }
            helper.runAfterDelay(61, () -> {
                helper.assertTrue(requestedWarp[0] && !control.active()
                                && fixture.owner.position().distanceTo(hole.position()) < 2,
                        "Self recall did not move the user to the hole ten blocks away");
                var visual = selfWarpVisual(fixture);
                helper.assertTrue(visual != null && fixture.owner.position().distanceTo(visual.landing()) < 2
                                && hole.position().distanceTo(visual.landing()) < 2,
                        "Self recall did not send a visual payload with the player's landing point");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_h6", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void disablerEndsHoleControlAndRemovesHoles(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act3OnStone(helper, "TuskDisabled");
            var first = floorHole(helper, fixture, 0, 5, true);
            var second = floorHole(helper, fixture, 2, 7, true);
            var control = startControl(helper, fixture, first);
            var body = control.projection();
            helper.assertTrue(body != null && holes(fixture).contains(first) && holes(fixture).contains(second),
                    "Disabler fixture requires two owned surface holes and a user projection");

            var caster = new TuskFixture(helper, "TuskDisabler");
            NeoForge.EVENT_BUS.post(new StandNullificationEvent.Others(
                    caster.owner, fixture.level, fixture.feet, 16, TuskAddon.id("gametest_disabler")));

            helper.assertTrue(!control.active(), "Disabler left the victim in hole control");
            helper.assertTrue(first.isRemoved() && second.isRemoved() && holes(fixture).isEmpty(),
                    "Disabler left the victim's holes behind");
            helper.assertTrue(body.isRemoved(), "Disabler left the hole body behind");
            helper.succeed();
        });
    }

    private static TuskFixture act3OnStone(GameTestHelper helper, String name) {
        var fixture = TuskNailGameTests.summon(helper, name, 2, 2);
        TuskNailGameTests.stoneFloor(fixture, -2, 4, -2, 12);
        fixture.owner.setOnGround(true);
        return fixture;
    }

    private static NailHoleEntity floorHole(
            GameTestHelper helper, TuskFixture fixture, int x, int z, boolean act3) {
        Vec3 surface = fixture.feet.add(x, 0, z);
        BlockPos support = BlockPos.containing(surface).below();
        var hit = new BlockHitResult(surface, Direction.UP, support, false);
        var hole = new NailHoleEntity(fixture.owner, hit, false, 5.0F);
        if (act3) {
            hole.setAct3();
        }
        helper.assertTrue(fixture.level.addFreshEntity(hole), "Could not add the surface hole");
        return hole;
    }

    private static HoleControl startControl(GameTestHelper helper, TuskFixture fixture, NailHoleEntity hole) {
        Vec3 aim = hole.position().subtract(fixture.owner.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance()));
        fixture.owner.setYRot(yaw);
        fixture.owner.setYHeadRot(yaw);
        fixture.owner.setXRot(pitch);
        helper.assertTrue(HoleControl.selected(fixture.owner) == hole,
                "ACT3 hole control did not select the aimed-at hole");
        TuskNailGameTests.resolved(fixture, HOLE_CONTROL);
        TuskNailGameTests.click(fixture, HOLE_CONTROL);
        var control = TuskAddon.state(fixture.owner).holes();
        helper.assertTrue(control.active() && control.hole() == hole && hole.isControlled(),
                "ACT3 failed to control the selected hole");
        return control;
    }

    private static void sendInput(TuskFixture fixture, Vec3 motion, boolean warp) {
        var input = new TuskHoleInputPayload(motion, Direction.UP, FORWARD, warp, false);
        TuskHoleInputPayload.handle(input, new ServerPayloadContext(fixture.owner.connection, input.type().id()));
    }

    private static List<? extends NailHoleEntity> holes(TuskFixture fixture) {
        return fixture.level.getEntities(TuskAddon.NAIL_HOLE_ENTITY.get(), hole -> hole.ownedBy(fixture.owner));
    }

    private static TuskRecallVisualPayload selfWarpVisual(TuskFixture fixture) {
        fixture.channel.flushOutbound();
        TuskRecallVisualPayload found = null;
        for (Object message = fixture.channel.readOutbound(); message != null; message = fixture.channel.readOutbound()) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof TuskRecallVisualPayload visual
                    && visual.entityId() == fixture.owner.getId() && visual.selfWarp() && visual.started() >= 0) {
                found = visual;
            }
        }
        return found;
    }
}
