package rotp.addons.ger.evolution;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.control.PlayerFlightTransit;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.stand.StandUserSize;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.NeoForgeMod;

/**
 * The end of the first evolution: from {@link GerEvolutionTimeline#RISE} on its user is held in the air beside Requiem.
 * The server puts them on the way of {@link Rise#at} each tick; their own client reckons the same way from the synced
 * state (GerEvolutionRiseClient), so that nothing pulls at them.
 */
public final class GerEvolutionRise {
    private static final double HEIGHT_BLOCKS = 1.5D;
    private static final double HEAD_ROOM_BLOCKS = 0.25D;
    /** Requiem's feet from the user's while both are up: to their left, up, and before them. The poses are made for it. */
    private static final Vec3 REQUIEM_BESIDE_USER = new Vec3(0.94D, 0.32D, 0.5D);
    /** From where her feet are to the tips on her head, 2.61 in the pose, and what she sways in it. */
    private static final float REQUIEM_HEIGHT_BLOCKS = 2.65F;
    private static final float REQUIEM_WIDTH_BLOCKS = 0.6F;
    private static final int SLOW_FALLING_TICKS = 100;
    /** Whoever hangs in the air for 80 ticks is thrown out by a server without flight, unless they may fly. */
    private static final AttributeModifier MAY_HANG = new AttributeModifier(
            GoldExperienceRequiemAddon.id("evolution_rise"), 1.0D, AttributeModifier.Operation.ADD_VALUE);

    /**
     * @param from      the user's place when they were taken up
     * @param yaw       their turn then, in degrees: Requiem's place goes by it, not by where they look since
     * @param height    in blocks, 0 where there is no room above them
     * @param requiemUp how much higher than the user Requiem stands at the top, in blocks; below 0 under a low ceiling
     */
    public record Rise(Vec3 from, float yaw, float height, float requiemUp) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Rise> STREAM_CODEC = StreamCodec.of(
                (buffer, rise) -> {
                    buffer.writeVec3(rise.from);
                    buffer.writeFloat(rise.yaw);
                    buffer.writeFloat(rise.height);
                    buffer.writeFloat(rise.requiemUp);
                },
                buffer -> new Rise(buffer.readVec3(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat()));

        /** The user's place at this tick of the evolution. */
        public Vec3 at(float elapsed) {
            float way = Mth.clamp((elapsed - GerEvolutionTimeline.RISE)
                    / (GerEvolutionTimeline.RISE_TOP - GerEvolutionTimeline.RISE), 0.0F, 1.0F);
            float back = 2.0F - 2.0F * way;
            float share = way < 0.5F ? 4.0F * way * way * way : 1.0F - back * back * back / 2.0F;
            return from.add(0.0D, height * share, 0.0D);
        }
    }

    private GerEvolutionRise() {}

    /**
     * Where Requiem stands from the user's feet, in blocks along the axes of the world, as far from them as their size asks
     * for: the core scales a Stand's place so. On both sides, and without a Stand: the evolution's picture and Requiem
     * herself stand by this one number.
     *
     * @param yaw the user's turn when they were taken up, in degrees
     * @param up  how much higher than the user, in blocks: {@link Rise#requiemUp}
     */
    public static Vec3 requiemOffset(LivingEntity user, float yaw, float up) {
        double size = StandUserSize.of(user).visualScale();
        return new Vec3(REQUIEM_BESIDE_USER.x * size, up, REQUIEM_BESIDE_USER.z * size).yRot(-yaw * Mth.DEG_TO_RAD);
    }

    /** After a first evolution. The picture has Requiem beside whoever is not held in the air too, by their look and as high. */
    static GerEvolutionEntrance entrance(LivingEntity user, @Nullable Rise rise) {
        if (rise == null) {
            float yaw = user.getYHeadRot();
            return new GerEvolutionEntrance(requiemOffset(user, yaw, 0.0F), yaw, user.getY(), true);
        }
        return new GerEvolutionEntrance(requiemOffset(user, rise.yaw(), rise.requiemUp()), rise.yaw(), rise.from().y, true);
    }

    /** Server. Takes away what a rise has left on a player who is in none, however it ended. */
    static void clearLeftovers(ServerPlayer player, GerPlayerState state) {
        if (state.rise() == null) {
            mayHang(player, false);
        }
    }

    /**
     * Server, once in each tick of a first evolution.
     *
     * @return whether the clients have to hear of it
     */
    static boolean tick(ServerPlayer player, GerPlayerState state) {
        int elapsed = state.evolutionElapsed();
        if (elapsed == GerEvolutionTimeline.RISE && canBeHeld(player)) {
            player.stopFallFlying();
            Vec3 from = player.position();
            state.setRise(rise(player, from, player.getYRot(), roomAbove(player, from, HEIGHT_BLOCKS)));
            mayHang(player, true);
            hold(player, from);
            return true;
        }
        Rise rise = state.rise();
        if (rise == null) {
            return false;
        }
        if (!canBeHeld(player)) {
            letGo(player, state);
            return true;
        }
        Vec3 before = rise.at(elapsed - 1);
        Vec3 now = rise.at(elapsed);
        double step = now.y - before.y;
        if (step > 0.0D && roomAbove(player, before, step) < step - 1.0E-3D) {
            // Something has come over them since: they stay where they are.
            state.setRise(rise(player, before, rise.yaw(), 0.0D));
            hold(player, before);
            return true;
        }
        hold(player, now);
        return false;
    }

    /** Server. Their body is their own again; a living one comes down slowly. */
    static void letGo(ServerPlayer player, GerPlayerState state) {
        if (state.rise() == null) {
            return;
        }
        state.setRise(null);
        mayHang(player, false);
        if (player.isAlive()) {
            sinkSlowly(player);
        }
    }

    static void sinkSlowly(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALLING_TICKS, 0, false, false, true));
    }

    // Somebody else has the body: what they ride, who grips them, gravity that points elsewhere, a teleport on its way.
    private static boolean canBeHeld(ServerPlayer player) {
        return !player.isPassenger() && LivingComponentGrab.getEntityGrabbing(player) == null
                && DirectionalGravityApi.getEffectiveDirection(player) == Direction.DOWN
                && !PlayerFlightTransit.awaitingTeleport(player);
    }

    private static void hold(ServerPlayer player, Vec3 place) {
        player.setPos(place);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        // Without it the connection puts them back to where their client last was, as soon as this tick is over.
        player.connection.resetPosition();
    }

    private static double roomAbove(ServerPlayer player, Vec3 feet, double wanted) {
        double free = wayUp(player, player.getDimensions(Pose.STANDING).makeBoundingBox(feet), wanted + HEAD_ROOM_BLOCKS);
        return Mth.clamp(free - HEAD_ROOM_BLOCKS, 0.0D, wanted);
    }

    /** With Requiem's head below the ceiling, but her feet never below where the user's were. */
    private static Rise rise(ServerPlayer player, Vec3 from, float yaw, double height) {
        float size = StandUserSize.of(player).visualScale();
        EntityDimensions requiem = EntityDimensions.scalable(REQUIEM_WIDTH_BLOCKS, REQUIEM_HEIGHT_BLOCKS).scale(size);
        double wanted = height + REQUIEM_BESIDE_USER.y * size;
        double free = wayUp(player, requiem.makeBoundingBox(from.add(requiemOffset(player, yaw, 0.0F))), wanted);
        if (free < 0.0D) {
            // A Stand may be in a wall. What is over the user then tells how high the room is.
            free = wayUp(player, requiem.makeBoundingBox(from), wanted);
        }
        return new Rise(from, yaw, (float) height, (float) (Math.max(free, 0.0D) - height));
    }

    /** How far the body can go up before it meets a block, at most this way; -1 when it is in one already. */
    private static double wayUp(ServerPlayer player, AABB body, double way) {
        if (!player.level().noBlockCollision(player, body.deflate(1.0E-5D))) {
            return -1.0D;
        }
        return Shapes.collide(Direction.Axis.Y, body,
                player.level().getBlockCollisions(player, body.expandTowards(0.0D, way, 0.0D)), way);
    }

    private static void mayHang(ServerPlayer player, boolean on) {
        mayHang(player, MAY_HANG, on);
    }

    /**
     * Server. Whether a player who is held in the air by us is spared the throwing out of a server without flight.
     *
     * @param by the holder's own modifier, so that the end of one hold does not end another
     */
    public static void mayHang(ServerPlayer player, AttributeModifier by, boolean on) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null || flight.hasModifier(by.id()) == on) {
            return;
        }
        if (on) {
            flight.addTransientModifier(by);
        }
        else {
            flight.removeModifier(by.id());
        }
    }
}
