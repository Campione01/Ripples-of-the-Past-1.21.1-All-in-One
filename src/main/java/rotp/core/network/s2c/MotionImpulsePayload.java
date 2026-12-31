package rotp.core.network.s2c;

import rotp.core.api.entity.SteeredMotion;
import rotp.core.core.JojoMod;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** To the pushed player alone ({@link SteeredMotion#push}): what their own client adds to their motion, in vanilla blocks per tick. */
public record MotionImpulsePayload(double x, double y, double z, double maxSpeed) implements CustomPacketPayload {
	public static final Type<MotionImpulsePayload> TYPE = new Type<>(JojoMod.resLoc("motion_impulse"));
	public static final StreamCodec<ByteBuf, MotionImpulsePayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, MotionImpulsePayload::x,
			ByteBufCodecs.DOUBLE, MotionImpulsePayload::y,
			ByteBufCodecs.DOUBLE, MotionImpulsePayload::z,
			ByteBufCodecs.DOUBLE, MotionImpulsePayload::maxSpeed,
			MotionImpulsePayload::checked);

	private static MotionImpulsePayload checked(double x, double y, double z, double maxSpeed) {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !(maxSpeed >= 0)) {
			throw new DecoderException("motion impulse " + x + ", " + y + ", " + z + " up to " + maxSpeed);
		}
		return new MotionImpulsePayload(x, y, z, maxSpeed);
	}

	@Override
	public Type<MotionImpulsePayload> type() {
		return TYPE;
	}

	public void handle(IPayloadContext context) {
		SteeredMotion.addTo(context.player(), new Vec3(x, y, z), maxSpeed);
	}
}
