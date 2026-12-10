package rotp.core.network.s2c;

import java.util.Optional;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.client.shader.ModShaders;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopState.SegmentPresentation;
import rotp.core.util.functions_network.NetworkUtil;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

public record TrTimeStopInstancePacket(int id, int ticksLeft, int totalTicks, int chunkX, int chunkZ, int chunkRange, int userId, String visualRoute, Optional<ResourceLocation> standTypeId, Optional<ResourceLocation> selectedSkin, int resumeSoundUserId, int resumeVoiceLineUserId, boolean ticksManuallySet, boolean forceResumeVoiceLine, float staminaCostTick, int ticksPassed, boolean refundUnusedStartCost, boolean remove, boolean openingVisual, SegmentPresentation presentation, long segmentToken, boolean absolute, boolean mayExtend) implements CustomPacketPayload {
	private static final int MAX_VISUAL_ROUTE_LENGTH = 128;
	private static CustomPacketPayload.Type<TrTimeStopInstancePacket> type;

	public TrTimeStopInstancePacket {
		visualRoute = NetworkPayloadValidation.requireUtfLength(
				visualRoute, MAX_VISUAL_ROUTE_LENGTH, "time-stop visual route");
	}

	public TrTimeStopInstancePacket(int id, int ticksLeft, int totalTicks, int chunkX, int chunkZ, int chunkRange,
			int userId, String visualRoute, Optional<ResourceLocation> standTypeId, Optional<ResourceLocation> selectedSkin,
			int resumeSoundUserId, int resumeVoiceLineUserId, boolean ticksManuallySet, boolean forceResumeVoiceLine,
			float staminaCostTick, int ticksPassed, boolean refundUnusedStartCost, boolean remove, boolean openingVisual) {
		this(id, ticksLeft, totalTicks, chunkX, chunkZ, chunkRange, userId, visualRoute, standTypeId, selectedSkin,
				resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed,
				refundUnusedStartCost, remove, openingVisual, SegmentPresentation.FULL_OPENING, 0);
	}

	public TrTimeStopInstancePacket(int id, int ticksLeft, int totalTicks, int chunkX, int chunkZ, int chunkRange,
			int userId, String visualRoute, Optional<ResourceLocation> standTypeId, Optional<ResourceLocation> selectedSkin,
			int resumeSoundUserId, int resumeVoiceLineUserId, boolean ticksManuallySet, boolean forceResumeVoiceLine,
			float staminaCostTick, int ticksPassed, boolean refundUnusedStartCost, boolean remove, boolean openingVisual,
			SegmentPresentation presentation, long segmentToken) {
		this(id, ticksLeft, totalTicks, chunkX, chunkZ, chunkRange, userId, visualRoute, standTypeId, selectedSkin,
				resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick,
				ticksPassed, refundUnusedStartCost, remove, openingVisual, presentation, segmentToken, false);
	}

	public TrTimeStopInstancePacket(int id, int ticksLeft, int totalTicks, int chunkX, int chunkZ, int chunkRange,
			int userId, String visualRoute, Optional<ResourceLocation> standTypeId, Optional<ResourceLocation> selectedSkin,
			int resumeSoundUserId, int resumeVoiceLineUserId, boolean ticksManuallySet, boolean forceResumeVoiceLine,
			float staminaCostTick, int ticksPassed, boolean refundUnusedStartCost, boolean remove, boolean openingVisual,
			SegmentPresentation presentation, long segmentToken, boolean absolute) {
		this(id, ticksLeft, totalTicks, chunkX, chunkZ, chunkRange, userId, visualRoute, standTypeId, selectedSkin,
				resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick,
				ticksPassed, refundUnusedStartCost, remove, openingVisual, presentation, segmentToken, absolute, false);
	}

	public TimeStopState.Instance toInstance() {
		return new TimeStopState.Instance(id, ticksLeft, totalTicks, new ChunkPos(chunkX, chunkZ), chunkRange,
				userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId,
				ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
	}

	public TimeStopState.ClientSegment toClientSegment() {
		return new TimeStopState.ClientSegment(presentation, segmentToken, mayExtend);
	}

	/** Fired on the client before an instantly suspended world-stop segment is cleared. */
	public static final class SuspensionEnd extends Event {
		private final TimeStopState.Instance instance;
		private final long segmentToken;

		private SuspensionEnd(TimeStopState.Instance instance, long segmentToken) {
			this.instance = instance;
			this.segmentToken = segmentToken;
		}

		public TimeStopState.Instance instance() { return instance; }
		public long segmentToken() { return segmentToken; }
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<TrTimeStopInstancePacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrTimeStopInstancePacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, TrTimeStopInstancePacket> reader() {
			return STREAM_CODEC;
		}

		public static final StreamCodec<RegistryFriendlyByteBuf, TrTimeStopInstancePacket> STREAM_CODEC = StreamCodec.ofMember(
				TrTimeStopInstancePacket::write, TrTimeStopInstancePacket::new);

		@Override
		public void handle(TrTimeStopInstancePacket payload, IPayloadContext context) {
			Level level = context.player().level();
			TimeStopState.bindClientPhysicsLevel(level);
			if (payload.remove) {
				if (payload.id == -1) {
					TimeStopState.clearClientInstances();
				}
				else {
					if (payload.presentation == SegmentPresentation.SUSPEND_END) {
						if (TimeStopState.getClientSegment(payload.id).segmentToken() != payload.segmentToken) {
							return;
						}
						TimeStopState.getClientPhysicsInstance(level, payload.id).ifPresent(instance ->
								NeoForge.EVENT_BUS.post(new SuspensionEnd(instance, payload.segmentToken)));
					}
					boolean keptForExtension = payload.presentation != SegmentPresentation.SUSPEND_END
							&& TimeStopState.getClientSegment(payload.id).mayExtend();
					TimeStopState.removeClientInstance(payload.id);
					if (keptForExtension) {
						ModShaders shaders = ModShaders.getInstance();
						if (shaders != null && shaders.timeStopShaderManager != null) {
							shaders.timeStopShaderManager.beginEndFade();
						}
					}
				}
				ClientTimeStopHandler.updateTimeStopTicksLeft();
				return;
			}
			TimeStopState.Instance instance = payload.toInstance();
			TimeStopState.putClientInstance(level, instance, payload.toClientSegment());
			ClientTimeStopHandler.updateTimeStopTicksLeft();
			if (payload.openingVisual) {
				ModShaders shaders = ModShaders.getInstance();
				if (shaders != null && shaders.timeStopShaderManager != null) {
					shaders.timeStopShaderManager.setTimeStopVisuals(instance);
				}
			}
		}
	}

	public TrTimeStopInstancePacket(RegistryFriendlyByteBuf buf) {
		this(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readUtf(MAX_VISUAL_ROUTE_LENGTH), NetworkUtil.readOptional(buf, ResourceLocation.STREAM_CODEC), NetworkUtil.readOptional(buf, ResourceLocation.STREAM_CODEC), buf.readInt(), buf.readInt(), buf.readBoolean(), buf.readBoolean(), buf.readFloat(), buf.readInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readEnum(SegmentPresentation.class), buf.readVarLong(), buf.readBoolean(), buf.readBoolean());
	}

	public void write(RegistryFriendlyByteBuf buf) {
		buf.writeInt(id);
		buf.writeInt(ticksLeft);
		buf.writeInt(totalTicks);
		buf.writeInt(chunkX);
		buf.writeInt(chunkZ);
		buf.writeInt(chunkRange);
		buf.writeInt(userId);
		buf.writeUtf(visualRoute, MAX_VISUAL_ROUTE_LENGTH);
		NetworkUtil.writeOptional(standTypeId, buf, ResourceLocation.STREAM_CODEC);
		NetworkUtil.writeOptional(selectedSkin, buf, ResourceLocation.STREAM_CODEC);
		buf.writeInt(resumeSoundUserId);
		buf.writeInt(resumeVoiceLineUserId);
		buf.writeBoolean(ticksManuallySet);
		buf.writeBoolean(forceResumeVoiceLine);
		buf.writeFloat(staminaCostTick);
		buf.writeInt(ticksPassed);
		buf.writeBoolean(refundUnusedStartCost);
		buf.writeBoolean(remove);
		buf.writeBoolean(openingVisual);
		buf.writeEnum(presentation);
		buf.writeVarLong(segmentToken);
		buf.writeBoolean(absolute);
		buf.writeBoolean(mayExtend);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
