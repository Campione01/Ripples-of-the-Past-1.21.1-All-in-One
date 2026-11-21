package rotp.core.network.s2c;

import rotp.core.PacketsRegister;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.client.input.TemporalSuspensionClientState;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.ability.AbilityId;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TrTemporalSuspensionPacket(AbilityId abilityId, Snapshot snapshot) implements CustomPacketPayload {
	public static final Type<TrTemporalSuspensionPacket> TYPE = new Type<>(JojoMod.resLoc("temporal_suspension"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TrTemporalSuspensionPacket> STREAM_CODEC =
			StreamCodec.ofMember(TrTemporalSuspensionPacket::write, TrTemporalSuspensionPacket::read);

	public static void send(ServerPlayer owner, AbilityId abilityId, Snapshot snapshot) {
		if (owner.connection != null) {
			PacketDistributor.sendToPlayer(owner, new TrTemporalSuspensionPacket(abilityId, snapshot));
		}
	}

	private void write(RegistryFriendlyByteBuf buf) {
		AbilityId.STREAM_CODEC.encode(buf, abilityId);
		buf.writeVarLong(snapshot.sessionId());
		buf.writeVarInt(snapshot.revision());
		buf.writeVarInt(snapshot.segmentOrdinal());
		buf.writeEnum(snapshot.phase());
		buf.writeVarLong(snapshot.serverGameTick());
		buf.writeVarInt(snapshot.holdWindowTotalTicks());
		buf.writeVarInt(snapshot.holdTicksRemaining());
		buf.writeVarInt(snapshot.storedDurationTicks());
		buf.writeVarInt(snapshot.activeDurationTicksRemaining());
		buf.writeVarInt(snapshot.suspensionsUsed());
		buf.writeVarInt(snapshot.maxSuspensions());
		buf.writeEnum(snapshot.normalAction());
		buf.writeEnum(snapshot.variationAction());
		buf.writeVarInt(snapshot.openerTotalTicks());
		buf.writeVarInt(snapshot.openerTicksRemaining());
	}

	private static TrTemporalSuspensionPacket read(RegistryFriendlyByteBuf buf) {
		AbilityId abilityId = AbilityId.STREAM_CODEC.decode(buf);
		return new TrTemporalSuspensionPacket(abilityId, new Snapshot(
				buf.readVarLong(), buf.readVarInt(), buf.readVarInt(), buf.readEnum(Phase.class),
				buf.readVarLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
				buf.readVarInt(), buf.readVarInt(), buf.readEnum(Action.class), buf.readEnum(Action.class),
				buf.readVarInt(), buf.readVarInt()));
	}

	@Override
	public Type<TrTemporalSuspensionPacket> type() {
		return TYPE;
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<TrTemporalSuspensionPacket> {
		@Override
		public Type<TrTemporalSuspensionPacket> type() {
			return TYPE;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, TrTemporalSuspensionPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(TrTemporalSuspensionPacket packet, IPayloadContext context) {
			TemporalSuspensionClientState.receive(context.player(), packet.abilityId(), packet.snapshot());
		}
	}
}
