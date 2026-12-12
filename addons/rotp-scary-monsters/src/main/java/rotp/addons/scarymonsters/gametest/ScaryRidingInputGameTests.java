package rotp.addons.scarymonsters.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryRidingInputGameTests {
    private static final int TIMEOUT = GameTestChunkTickets.WAIT_TICKS + 65;

    private ScaryRidingInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_ride_guest_input", timeoutTicks = TIMEOUT)
    public static void aRightClickPacketRespectsGuestRidingPermission(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "RideWireOwner");
            // Server-side picking can hit the owner's Stand. Keep it out of both riders' sightlines.
            f.stand.moveTo(f.at(0, 0, -3));
            var mount = spawn(f, ScaryMonstersAddon.DINOSAUR.get(), "raptor_steed",
                    ScaryDinosaurType.MEDIUM, f.at(2.5, 0, 0));
            // Fix the effective size and yaw at the geometry where the seated guest covers the center.
            mount.getAttribute(Attributes.SCALE).setBaseValue(0.512D / mount.getSourceScale());
            mount.refreshDimensions();
            mount.setYRot(6.0F);
            var guest = f.player("RideWireGuest", f.at(2.5, 0, 2.5));
            var allowGuests = ScaryMonstersConfig.OTHERS_MAY_RIDE;
            boolean previous = allowGuests.get();
            try {
                allowGuests.set(false);
                rightClick(f, guest, mount);
                h.assertTrue(guest.getVehicle() == null && mount.getPassengers().isEmpty(),
                        "The guest's right-click packet mounted the raptor with othersMayRide disabled");

                allowGuests.set(true);
                rightClick(f, guest, mount);
                h.assertTrue(guest.getVehicle() == mount && mount.getControllingPassenger() == guest,
                        "The guest's right-click packet did not mount the raptor with othersMayRide enabled");

                rightClick(f, f.owner, mount, mount.position().add(0.0D, mount.getBbHeight() * 0.25D, 0.0D));
                h.assertTrue(f.owner.getVehicle() == null && mount.getPassengers().size() == 1
                                && mount.getControllingPassenger() == guest,
                        "The owner's right-click packet did not respect the occupied raptor seat");
            } finally {
                allowGuests.set(previous);
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_ride_flight_input", timeoutTicks = TIMEOUT)
    public static void mountedInputPacketsPowerFlightThenDiveAndDismount(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "RideWireFlight");
            var rider = f.owner;
            rider.moveTo(f.at(2.5, 3, 0));
            var mount = spawn(f, ScaryMonstersAddon.FLYING_DINOSAUR.get(), "quetzalcoatlus",
                    ScaryDinosaurType.LARGE, f.at(2.5, 3, 2.5));
            rightClick(f, rider, mount);
            h.assertTrue(rider.getVehicle() == mount, "The owner's right-click packet did not mount the quetzal");

            Vec3 start = mount.position();
            int stamina = mount.getFlightStaminaTicks();
            mountedInput(rider, 0.5F, true, false);
            h.runAfterDelay(6, () -> {
                h.assertTrue(mount.getZ() > start.z + 0.08D, "The mounted forward packet did not advance the quetzal");
                h.assertTrue(mount.getY() > start.y + 0.2D && mount.getFlightStaminaTicks() < stamina,
                        "The mounted jump packet did not climb and spend flight stamina");

                double diveStart = mount.getY();
                BlockPos pad = BlockPos.containing(mount.getX(), f.origin.y - 1.0D, mount.getZ());
                placeLandingBlock(f, pad);
                mountedInput(rider, 0.0F, false, true);
                h.runAfterDelay(6, () -> {
                    h.assertTrue(rider.getVehicle() == mount,
                            "The mounted crouch packet dismounted the rider in midair");
                    h.assertTrue(!mount.onGround() && mount.getY() < diveStart - 0.65D,
                            "The held crouch packet did not dive faster than a glide");
                    h.succeedWhen(() -> {
                        h.assertTrue(rider.getVehicle() == null && mount.getPassengers().isEmpty(),
                                "The held crouch packet did not dismount the rider on landing");
                        h.assertTrue(mount.onGround() && Math.abs(mount.getY() - (pad.getY() + 1.0D)) < 0.01D,
                                "The crouch dismount did not occur on the landing block");
                    });
                });
            });
        });
    }

    private static ScaryDinosaurEntity spawn(Fixture f, EntityType<? extends ScaryDinosaurEntity> type,
            String kindId, ScaryDinosaurType size, Vec3 position) {
        var mount = type.create(f.level);
        f.helper.assertTrue(mount != null, "Could not create " + kindId);
        mount.initialize(size, DinosaurKinds.get(false, DinosaurKinds.id(kindId)), 1, 1);
        mount.setPos(position);
        mount.setOwnerUuid(f.owner.getUUID());
        f.helper.assertTrue(f.level.addFreshEntity(mount), "Could not spawn " + kindId);
        return mount;
    }

    private static void rightClick(Fixture f, ServerPlayer player, ScaryDinosaurEntity mount) {
        rightClick(f, player, mount, mount.getBoundingBox().getCenter());
    }

    private static void rightClick(Fixture f, ServerPlayer player, ScaryDinosaurEntity mount, Vec3 aimPoint) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, aimPoint);
        Vec3 eyes = player.getEyePosition(1.0F);
        double entityReach = player.entityInteractionRange();
        double reach = Math.max(entityReach, player.blockInteractionRange());
        double blockDistanceSqr = eyes.distanceToSqr(player.pick(reach, 1.0F, false).getLocation());
        Vec3 ray = player.getViewVector(1.0F).scale(Math.sqrt(blockDistanceSqr));
        AABB search = player.getBoundingBox().expandTowards(ray).inflate(1.0D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eyes, eyes.add(ray), search,
                entity -> !entity.isSpectator() && entity.isPickable(), blockDistanceSqr);
        f.helper.assertTrue(hit != null && hit.getEntity() == mount && hit.getLocation().closerThan(eyes, entityReach),
                "The rider's eye ray did not pick the reachable " + mount.getKind().id());
        var packet = ServerboundInteractPacket.createInteractionPacket(hit.getEntity(), false, InteractionHand.MAIN_HAND);
        roundTrip(ServerboundInteractPacket.STREAM_CODEC, packet).handle(player.connection);
    }

    private static void mountedInput(ServerPlayer rider, float forward, boolean jump, boolean crouch) {
        var packet = new ServerboundPlayerInputPacket(0, forward, jump, crouch);
        roundTrip(ServerboundPlayerInputPacket.STREAM_CODEC, packet).handle(rider.connection);
    }

    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T packet) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, packet);
            return codec.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    private static void placeLandingBlock(Fixture f, BlockPos pad) {
        var previous = f.level.getBlockState(pad);
        f.helper.assertTrue(previous.isAir(), "The landing block site was occupied before the test");
        f.level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
        f.helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) {
                f.level.setBlockAndUpdate(pad, previous);
            }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) {
                f.level.setBlockAndUpdate(pad, previous);
            }
            @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
        });
    }
}
