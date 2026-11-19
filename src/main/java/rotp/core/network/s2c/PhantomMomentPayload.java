package rotp.core.network.s2c;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.PacketsRegister;
import rotp.core.api.phantom.PhantomMoment;
import rotp.core.client.phantom.PhantomMomentsClient;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A recorded moment, its look and how many ticks from now it comes due, to the one player who is to see it; with the id
 * and the source it can be taken back by (PhantomWithdrawPayload).
 */
public record PhantomMomentPayload(PhantomMoment moment, ResourceLocation look, int leadTicks, UUID id, UUID source)
		implements CustomPacketPayload {
	private static CustomPacketPayload.Type<PhantomMomentPayload> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<PhantomMomentPayload> {
		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<PhantomMomentPayload> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, PhantomMomentPayload> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(PhantomMomentPayload payload, IPayloadContext context) {
			PhantomMomentsClient.accept(payload.moment(), payload.look(), payload.leadTicks(), payload.id(), payload.source());
		}
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, PhantomMomentPayload> STREAM_CODEC =
			StreamCodec.ofMember(PhantomMomentPayload::encode, PhantomMomentPayload::decode);

	private static final StreamCodec<io.netty.buffer.ByteBuf, ResourceKey<Level>> DIMENSION =
			ResourceKey.streamCodec(Registries.DIMENSION);

	private void encode(RegistryFriendlyByteBuf buffer) {
		UUIDUtil.STREAM_CODEC.encode(buffer, moment.subject());
		DIMENSION.encode(buffer, moment.dimension());
		buffer.writeDouble(moment.place().x);
		buffer.writeDouble(moment.place().y);
		buffer.writeDouble(moment.place().z);
		buffer.writeBoolean(moment.profile() != null);
		if (moment.profile() != null) {
			ByteBufCodecs.GAME_PROFILE.encode(buffer, moment.profile());
		}
		buffer.writeVarInt(moment.ticks().size());
		for (byte[] tick : moment.ticks()) {
			buffer.writeByteArray(tick);
		}
		buffer.writeVarInt(moment.momentTick());
		buffer.writeResourceLocation(look);
		buffer.writeVarInt(leadTicks);
		UUIDUtil.STREAM_CODEC.encode(buffer, id);
		UUIDUtil.STREAM_CODEC.encode(buffer, source);
	}

	private static PhantomMomentPayload decode(RegistryFriendlyByteBuf buffer) {
		UUID subject = UUIDUtil.STREAM_CODEC.decode(buffer);
		ResourceKey<Level> dimension = DIMENSION.decode(buffer);
		Vec3 place = new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
		GameProfile profile = buffer.readBoolean() ? ByteBufCodecs.GAME_PROFILE.decode(buffer) : null;
		int count = buffer.readVarInt();
		if (count < 1 || count > PhantomMoment.MAX_TICKS) {
			throw new IllegalArgumentException("A phantom moment of " + count + " ticks");
		}
		List<byte[]> ticks = new ArrayList<>(count);
		for (int index = 0; index < count; index++) {
			ticks.add(buffer.readByteArray(PhantomMoment.MAX_TICK_BYTES));
		}
		int momentTick = buffer.readVarInt();
		ResourceLocation look = buffer.readResourceLocation();
		int leadTicks = buffer.readVarInt();
		UUID id = UUIDUtil.STREAM_CODEC.decode(buffer);
		UUID source = UUIDUtil.STREAM_CODEC.decode(buffer);
		return new PhantomMomentPayload(new PhantomMoment(subject, dimension, place, profile, ticks, momentTick), look, leadTicks,
				id, source);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
