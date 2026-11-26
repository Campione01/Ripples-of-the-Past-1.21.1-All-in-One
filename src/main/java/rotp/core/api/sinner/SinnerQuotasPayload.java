package rotp.core.api.sinner;

import rotp.core.core.JojoMod;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SinnerQuotasPayload(SinnerQuotas.Quotas quotas) implements CustomPacketPayload {
	public static final Type<SinnerQuotasPayload> TYPE = new Type<>(JojoMod.resLoc("sinner_quotas"));
	public static final StreamCodec<ByteBuf, SinnerQuotasPayload> STREAM_CODEC =
			ByteBufCodecs.fromCodec(SinnerQuotas.Quotas.CODEC).map(SinnerQuotasPayload::new, SinnerQuotasPayload::quotas);

	@Override
	public Type<SinnerQuotasPayload> type() {
		return TYPE;
	}

	public static void handle(SinnerQuotasPayload payload, IPayloadContext context) {
		SinnerQuotas.acceptClientQuotas(payload.quotas());
	}
}
