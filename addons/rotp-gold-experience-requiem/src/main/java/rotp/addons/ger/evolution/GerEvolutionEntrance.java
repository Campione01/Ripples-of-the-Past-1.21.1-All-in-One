package rotp.addons.ger.evolution;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/**
 * Where the evolution's picture ends and Requiem comes in, before she goes over to her usual place.
 *
 * @param fromUser from the user's feet, in blocks along the axes of the world
 * @param yaw      her turn there, in degrees
 * @param floorY   she does not sink below it with her user
 * @param inAir    beside a user who was taken up, in the pose of the two; else where Gold Experience stood
 */
public record GerEvolutionEntrance(Vec3 fromUser, float yaw, double floorY, boolean inAir) {
    public static final StreamCodec<RegistryFriendlyByteBuf, GerEvolutionEntrance> STREAM_CODEC = StreamCodec.of(
            (buffer, entrance) -> {
                buffer.writeBoolean(entrance.inAir);
                buffer.writeVec3(entrance.fromUser);
                buffer.writeDouble(entrance.floorY);
                buffer.writeFloat(entrance.yaw);
            },
            buffer -> {
                boolean inAir = buffer.readBoolean();
                Vec3 fromUser = buffer.readVec3();
                double floorY = buffer.readDouble();
                return new GerEvolutionEntrance(fromUser, buffer.readFloat(), floorY, inAir);
            });
}
