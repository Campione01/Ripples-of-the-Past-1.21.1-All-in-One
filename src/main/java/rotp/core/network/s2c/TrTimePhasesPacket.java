package rotp.core.network.s2c;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.api.time.TimeFields.Phase;
import rotp.core.core.JojoMod;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.subsystems.time.TimeFieldMirror;

/** The actual extra steps of tracked spawns. Never a command to run another gameplay tick. */
public record TrTimePhasesPacket(ResourceKey<Level> dimension, long session, long generation, long tick,
		List<Entry> entries) implements CustomPacketPayload {
	public static final Type<TrTimePhasesPacket> TYPE = new Type<>(JojoMod.resLoc("time_phases"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TrTimePhasesPacket> STREAM_CODEC =
			StreamCodec.ofMember(TrTimePhasesPacket::write, TrTimePhasesPacket::read);
	public static final int PAGE_SIZE = 1024;

	public record Entry(int id, UUID spawn, Phase phase) {}

	public TrTimePhasesPacket {
		NetworkPayloadValidation.requireOutboundGeneration(session, "time phase session");
		NetworkPayloadValidation.requireOutboundGeneration(generation, "time phase batch");
		NetworkPayloadValidation.requireOutboundCollectionSize(entries.size(), PAGE_SIZE, "time phases");
		entries = List.copyOf(entries);
	}

	@Override
	public Type<TrTimePhasesPacket> type() {
		return TYPE;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeResourceKey(dimension);
		buf.writeVarLong(session);
		buf.writeVarLong(generation);
		buf.writeLong(tick);
		buf.writeVarInt(entries.size());
		for (Entry entry : entries) {
			buf.writeVarInt(entry.id);
			buf.writeUUID(entry.spawn);
			buf.writeVarLong(entry.phase.executed());
			buf.writeVarLong(entry.phase.owed());
			buf.writeVarLong(entry.phase.totalExecuted());
		}
	}

	private static TrTimePhasesPacket read(RegistryFriendlyByteBuf buf) {
		ResourceKey<Level> dimension = buf.readResourceKey(Registries.DIMENSION);
		long session = NetworkPayloadValidation.requireGeneration(buf.readVarLong(), "time phase session");
		long generation = NetworkPayloadValidation.requireGeneration(buf.readVarLong(), "time phase batch");
		long tick = buf.readLong();
		int count = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(), PAGE_SIZE, "time phases");
		List<Entry> entries = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			entries.add(new Entry(buf.readVarInt(), buf.readUUID(),
					new Phase(tick, buf.readVarLong(), buf.readVarLong(), buf.readVarLong())));
		}
		return new TrTimePhasesPacket(dimension, session, generation, tick, entries);
	}

	public static void handle(TrTimePhasesPacket packet, IPayloadContext context) {
		TimeFieldMirror.receive(context.player().level(), packet);
	}
}
