package rotp.core.network.s2c;

import rotp.core.api.soul.SoulDescent;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.descent.SoulDescentViews;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A soul's descent onto its body (SoulDescent), to the clients that track the body: its source, its length and how far
 * into it the body is; {@code elapsed == ticks} lands it.
 */
public record SoulDescentPayload(int entityId, ResourceLocation source, int ticks, int elapsed) implements CustomPacketPayload {
	public static final Type<SoulDescentPayload> TYPE = new Type<>(JojoMod.resLoc("soul_descent"));
	public static final StreamCodec<ByteBuf, SoulDescentPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SoulDescentPayload::entityId,
			ResourceLocation.STREAM_CODEC, SoulDescentPayload::source,
			ByteBufCodecs.VAR_INT, SoulDescentPayload::ticks,
			ByteBufCodecs.VAR_INT, SoulDescentPayload::elapsed,
			SoulDescentPayload::checked);

	public static SoulDescentPayload landing(int entityId, ResourceLocation source, int ticks) {
		return new SoulDescentPayload(entityId, source, ticks, ticks);
	}

	private static SoulDescentPayload checked(int entityId, ResourceLocation source, int ticks, int elapsed) {
		if (ticks < SoulDescent.MIN_TICKS || ticks > SoulDescent.MAX_TICKS || elapsed < 0 || elapsed > ticks) {
			throw new DecoderException("soul descent of " + ticks + " ticks, " + elapsed + " in");
		}
		return new SoulDescentPayload(entityId, source, ticks, elapsed);
	}

	@Override
	public Type<SoulDescentPayload> type() {
		return TYPE;
	}

	public void handle(IPayloadContext context) {
		SoulDescentViews.receive(entityId, source, ticks, elapsed);
	}
}
