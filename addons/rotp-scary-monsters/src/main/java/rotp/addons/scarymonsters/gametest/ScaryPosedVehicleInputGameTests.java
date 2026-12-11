package rotp.addons.scarymonsters.gametest;

import java.util.concurrent.atomic.AtomicBoolean;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryPosedVehicleInputGameTests {
    private static final int TIMEOUT = 120 + GameTestChunkTickets.WAIT_TICKS;
    private static final double ATTACK_DAMAGE = 2.0D;

    private ScaryPosedVehicleInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_posed_vehicle_input", timeoutTicks = TIMEOUT)
    public static void boardingAPosedBoatSpringsItsAmbush(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "BoatOwner");
            Vec3 position = f.at(4.0D, 0.0D, 0.0D);
            OnlinePlayer guest = f.player("BoatGuest", position.add(0.0D, 0.0D, 2.0D));

            // Let the online player's login protection expire before testing the ambush damage.
            h.runAfterDelay(65, () -> {
                var source = EntityType.BOAT.create(f.level);
                h.assertTrue(source != null, "Could not create the oak boat source");
                source.setPos(position);
                var sourceUuid = source.getUUID();
                CompoundTag snapshot = new CompoundTag();
                h.assertTrue(source.save(snapshot), "Could not save the oak boat source");

                var server = f.level.getServer();
                boolean previousPvp = server.isPvpAllowed();
                server.setPvpAllowed(true);
                try {
                    ScaryDinosaurEntity dinosaur = poseBoat(f, position, snapshot);
                    var entity = f.level.getEntity(sourceUuid);
                    h.assertTrue(entity instanceof Boat && !entity.isVehicle(), "The pose did not restore an empty boat");
                    Boat boat = (Boat) entity;
                    h.assertTrue(f.owner.canHarmPlayer(guest) && !guest.isPassenger(),
                            "Fixture must start with an unmounted survival guest the owner can harm");
                    EntityHitResult hit = pickBoat(h, guest, boat);
                    float health = guest.getHealth();
                    AtomicBoolean boarded = new AtomicBoolean();

                    // The real mount sends a position packet after boarding and before the ambush ejects the rider.
                    guest.observePackets(packet -> {
                        if (packet instanceof ClientboundPlayerPositionPacket && guest.getVehicle() == boat
                                && boat.hasPassenger(guest)) {
                            boarded.set(true);
                        }
                    });
                    try {
                        sendBoardingPacket(guest, hit);
                    } finally {
                        guest.observePackets(null);
                    }

                    h.assertTrue(boarded.get(), "The interaction packet did not board the guest on the posed boat");
                    h.assertTrue(!CreatureDisguise.isHeld(dinosaur) && !dinosaur.isInvisible()
                                    && boat.isRemoved() && f.level.getEntity(sourceUuid) == null,
                            "Boarding the posed boat did not immediately reveal the dinosaur and take back the boat");
                    var recaptured = dinosaur.getSourceEntityNbt();
                    h.assertTrue(!guest.isPassenger() && recaptured != null && recaptured.hasUUID("UUID")
                                    && recaptured.getUUID("UUID").equals(sourceUuid)
                                    && recaptured.getString("id").equals("minecraft:boat")
                                    && !recaptured.contains("Passengers"),
                            "The ambush did not dismount the guest and preserve the reclaimed boat");
                    double expected = health - 2.0D * ATTACK_DAMAGE;
                    h.assertTrue(Math.abs(guest.getHealth() - expected) < 0.01D,
                            "The boat ambush did not deal twice the dinosaur's attack damage. "
                                    + "Expected " + expected + ", got " + guest.getHealth());
                } finally {
                    server.setPvpAllowed(previousPvp);
                    var remaining = f.level.getEntity(sourceUuid);
                    if (remaining != null) remaining.discard();
                }
                h.succeed();
            });
        });
    }

    private static ScaryDinosaurEntity poseBoat(Fixture f, Vec3 position, CompoundTag snapshot) {
        var dinosaur = ScaryMonstersAddon.AQUATIC_DINOSAUR.get().create(f.level);
        f.helper.assertTrue(dinosaur != null, "Could not create the boat dinosaur");
        dinosaur.initialize(ScaryDinosaurType.MEDIUM, DinosaurKinds.get(false, DinosaurKinds.id("boat_plesio")), 1, 1);
        dinosaur.setPos(position);
        dinosaur.setOwnerUuid(f.owner.getUUID());
        dinosaur.setNoGravity(true);
        dinosaur.setNoAi(true);
        dinosaur.setObjectSource(ObjectSources.ENTITY, new CompoundTag());
        dinosaur.setSourceEntityNbt(snapshot);
        dinosaur.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ATTACK_DAMAGE);
        f.helper.assertTrue(f.level.addFreshEntity(dinosaur), "Could not spawn the boat dinosaur");

        var type = CreatureOrders.type(ScaryMonstersAddon.id("pose_as_source"));
        f.helper.assertTrue(type != null, "Pose as source is missing");
        var cooldown = ScaryMonstersConfig.POSE_COOLDOWN_SECONDS;
        double previous = cooldown.get();
        cooldown.set(0.0D);
        try {
            var answer = CreatureOrders.issue(f.owner, dinosaur, type, OrderParam.mode("on_use"));
            f.helper.assertTrue(CreatureDisguise.isHeld(dinosaur) && dinosaur.isInvisible(),
                    "Could not pose the boat dinosaur: " + answer.message());
        } finally {
            cooldown.set(previous);
        }
        return dinosaur;
    }

    private static EntityHitResult pickBoat(GameTestHelper helper, ServerPlayer guest, Boat boat) {
        guest.lookAt(EntityAnchorArgument.Anchor.EYES, boat.getBoundingBox().getCenter());
        Vec3 eyes = guest.getEyePosition(1.0F);
        double entityReach = guest.entityInteractionRange();
        double reach = Math.max(entityReach, guest.blockInteractionRange());
        double blockDistanceSqr = eyes.distanceToSqr(guest.pick(reach, 1.0F, false).getLocation());
        Vec3 ray = guest.getViewVector(1.0F).scale(Math.sqrt(blockDistanceSqr));
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(guest, eyes, eyes.add(ray),
                guest.getBoundingBox().expandTowards(ray).inflate(1.0D),
                entity -> !entity.isSpectator() && entity.isPickable(), blockDistanceSqr);
        helper.assertTrue(hit != null && hit.getEntity() == boat && hit.getLocation().closerThan(eyes, entityReach)
                        && hit.getLocation().distanceToSqr(eyes) < blockDistanceSqr,
                "The guest's eye ray did not pick the reachable posed boat");
        return hit;
    }

    private static void sendBoardingPacket(ServerPlayer guest, EntityHitResult hit) {
        var packet = ServerboundInteractPacket.createInteractionPacket(hit.getEntity(), false, InteractionHand.MAIN_HAND);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ServerboundInteractPacket.STREAM_CODEC.encode(buffer, packet);
            ServerboundInteractPacket.STREAM_CODEC.decode(buffer).handle(guest.connection);
        } finally {
            buffer.release();
        }
    }
}
