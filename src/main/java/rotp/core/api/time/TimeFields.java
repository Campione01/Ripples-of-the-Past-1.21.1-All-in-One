package rotp.core.api.time;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFieldMirror;
import rotp.core.subsystems.time.TimeFlowBudget;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopState.Instance;

/** Server queries never install a clock, load a chunk or grant a step. Client views are for presentation only. */
public final class TimeFields {
	private static final ResourceLocation STOP = JojoMod.resLoc("time_stop");
	static final int FADE_TICKS = 5;

	private TimeFields() {}

	public enum Shape { DIMENSION, SQUARE, CHUNKS, REALM_CIRCLE }

	/** Centers in blocks. The square's radius is inclusive in chunks, the circle's is in blocks. */
	public record Geometry(Shape shape, double centerX, double centerZ, double radius, Set<Long> chunks) {
		public Geometry {
			Objects.requireNonNull(shape);
			chunks = Set.copyOf(chunks);
			if (!Double.isFinite(centerX) || !Double.isFinite(centerZ) || !Double.isFinite(radius) || radius < 0
					|| shape == Shape.SQUARE && (radius != Math.rint(radius) || radius > Integer.MAX_VALUE)
					|| (shape == Shape.CHUNKS) != !chunks.isEmpty()) {
				throw new IllegalArgumentException("Invalid time field geometry");
			}
		}

		static Geometry square(ChunkPos center, int radius) {
			return new Geometry(radius < 0 ? Shape.DIMENSION : Shape.SQUARE,
					center.getMiddleBlockX(), center.getMiddleBlockZ(), Math.max(radius, 0), Set.of());
		}

		static Geometry chunks(Set<Long> chunks) {
			int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
			for (long chunk : chunks) {
				int x = ChunkPos.getX(chunk), z = ChunkPos.getZ(chunk);
				minX = Math.min(minX, x);
				minZ = Math.min(minZ, z);
				maxX = Math.max(maxX, x);
				maxZ = Math.max(maxZ, z);
			}
			return new Geometry(Shape.CHUNKS, (minX + (double) maxX + 1) * 8, (minZ + (double) maxZ + 1) * 8, 0, chunks);
		}

		public boolean covers(int chunkX, int chunkZ) {
			return switch (shape) {
				case DIMENSION -> true;
				case SQUARE -> Math.abs(chunkX - Math.floor(centerX / 16)) <= radius
						&& Math.abs(chunkZ - Math.floor(centerZ / 16)) <= radius;
				case CHUNKS -> chunks.contains(ChunkPos.asLong(chunkX, chunkZ));
				case REALM_CIRCLE -> {
					double dx = Math.max(0, Math.abs(centerX - (chunkX * 16.0 + 8)) - 8);
					double dz = Math.max(0, Math.abs(centerZ - (chunkZ * 16.0 + 8)) - 8);
					yield dx * dx + dz * dz <= radius * radius;
				}
			};
		}
	}

	/**
	 * An active field or its presentation after release. endTick is the current paid end (open-ended for a flow).
	 * Extension or early release can change it. Only a server release starts a fade.
	 */
	public record Visual(ResourceLocation source, @Nullable UUID fieldId, long segmentId, Geometry geometry,
			float rate, long startTick, long endTick, int fadeTicks, boolean absolute, boolean fading) {
		public Visual {
			Objects.requireNonNull(source);
			Objects.requireNonNull(geometry);
			if (fadeTicks < 0 || !Float.isFinite(rate) || (fieldId == null
					? segmentId <= 0 || rate != 0
					: segmentId != 0 || absolute || !TimeFlowFields.validFieldRate(rate))) {
				throw new IllegalArgumentException("Invalid time field visual");
			}
		}

		/** A 0x regional field keeps its UUID and does not become a combat stop. */
		public boolean still() {
			return fieldId != null && rate == TimeFlowFields.STILL_RATE;
		}

		public boolean stop() {
			return fieldId == null;
		}

		public float opacity(double gameTime) {
			if (!fading) return 1;
			return fadeTicks == 0 ? 0 : (float) Math.clamp(1 - (gameTime - endTick) / fadeTicks, 0, 1);
		}
	}

	/** Extra steps actually served this tick, still owed, and served since the current budget entry began. */
	public record Phase(long tick, long executed, long owed, long totalExecuted) {
		public static final Phase NONE = new Phase(Long.MIN_VALUE, 0, 0, 0);

		public Phase {
			if (executed < 0 || owed < 0 || totalExecuted < executed) {
				throw new IllegalArgumentException("Invalid executed time phase");
			}
		}
	}

	public enum StopDisposition { CLEAR, FREE, HELD, ABSOLUTE_FREE, ABSOLUTE_HELD }

	/**
	 * The winning rate source (null for normal time), field identity and covering movement segment (0 if absent).
	 * A still field alone reports HELD with a field ID and segment zero. Sight remains independent of movement.
	 */
	public record Sample(@Nullable ResourceLocation source, @Nullable UUID fieldId, long segmentId,
			@Nullable ResourceLocation personalSource, float effectiveRate, Phase phase,
			StopDisposition stop, boolean aware, boolean canMove) {}

	public record Rights(boolean seesEraser, boolean keepsPlace, boolean actsFreely, boolean exemptFromRewind) {}

	public static Rights rights(ServerPlayer witness, LivingEntity eraser, long rewindPoint) {
		return new Rights(TimeEraseWitnesses.seesEraser(witness, eraser), TimeEraseWitnesses.keepsPlace(witness, eraser),
				TimeEraseWitnesses.actsFreely(witness, eraser), TimeImmunities.exemptFromRewind(witness, rewindPoint));
	}

	// A query-local accumulator. Normal tick paths need neither this object nor a second pass over providers.
	static final class Selection {
		final ServerLevel level;
		final ChunkPos chunk;
		@Nullable ResourceLocation source;
		@Nullable UUID fieldId;
		@Nullable ResourceLocation personalSource;

		Selection(ServerLevel level, BlockPos pos) {
			this.level = level;
			this.chunk = new ChunkPos(pos);
		}
	}

	/**
	 * Project the body's chunk coverage at pos. Existing providers still inspect the live entity and a linked
	 * Stand or projectile still uses the live controller's clock. Its stop decision remains the body's own.
	 */
	public static Sample sample(ServerLevel level, BlockPos pos, Entity entity, EntityTimeRates.Channel channel) {
		if (entity.level() != level) throw new IllegalArgumentException("Subject belongs to another level");
		Selection selection = new Selection(level, pos);
		float rate = EntityTimeRates.sample(channel, entity, selection);
		Phase phase = channel == EntityTimeRates.Channel.ENTITY_TICK || vehicleMotion(channel, entity)
				? executedPhase(entity) : Phase.NONE;
		return finish(selection, entity, rate, phase);
	}

	static boolean vehicleMotion(EntityTimeRates.Channel channel, Entity entity) {
		return channel == EntityTimeRates.Channel.MOTION && (entity instanceof Boat || entity instanceof AbstractMinecart);
	}

	/** TIME is the dimension-wide clock. Only local work channels use regional rates and local stops. */
	public static Sample sample(ServerLevel level, BlockPos pos, LevelTimeRates.Channel channel) {
		Selection selection = new Selection(level, pos);
		float rate = LevelTimeRates.sample(channel, selection);
		Phase phase = switch (channel) {
			case RANDOM_TICKS -> phase(LevelTickRateState.randomPhase(level, selection.chunk.x, selection.chunk.z));
			case BLOCK_ENTITIES -> phase(LevelTickRateState.blockEntityPhase(level, pos));
			default -> Phase.NONE;
		};
		if (channel == LevelTimeRates.Channel.TIME) {
			return new Sample(selection.source, null, 0, null, rate, phase, StopDisposition.CLEAR, true, true);
		}
		return finish(selection, null, rate, phase);
	}

	private static Sample finish(Selection selected, @Nullable Entity entity, float rate, Phase phase) {
		TimeStopState state = stops(selected.level);
		Instance covering = null;
		if (state != null) {
			for (Instance stop : state.getInstances()) {
				if (!stop.isActive() || !stop.covers(selected.chunk)) continue;
				if (covering == null || stop.absolute() && !covering.absolute()
						|| stop.absolute() == covering.absolute() && stop.ticksLeft() > covering.ticksLeft()) {
					covering = stop;
				}
			}
		}
		if (covering == null) {
			return new Sample(selected.source, selected.fieldId, 0, selected.personalSource,
					rate, phase, rate == 0 && selected.fieldId != null ? StopDisposition.HELD : StopDisposition.CLEAR,
					true, rate != 0);
		}
		boolean held = entity == null || state.shouldFreezeAt(entity, selected.chunk);
		boolean aware = entity instanceof ServerPlayer player ? state.canPlayerSeeAndMoveAt(player, selected.chunk).canSee() : !held;
		StopDisposition disposition = covering.absolute()
				? (held ? StopDisposition.ABSOLUTE_HELD : StopDisposition.ABSOLUTE_FREE)
				: (held ? StopDisposition.HELD : StopDisposition.FREE);
		return new Sample(held ? covering.standTypeId().orElse(STOP) : selected.source,
				held ? null : selected.fieldId, state.getMovementSegmentToken(covering), selected.personalSource,
				held ? 0 : rate, phase, disposition, aware, !held && rate != 0);
	}

	@Nullable
	private static TimeStopState stops(ServerLevel level) {
		var type = ModDataAttachmentTypes.TIME_STOP.get();
		return level.hasData(type) ? level.getData(type) : null;
	}

	/** Immutable view for this client level only. A release fades visually without extending coverage. */
	public static List<Visual> visuals(Level level) {
		return TimeFieldMirror.visuals(level);
	}

	/** Last authoritative budget sample for this spawn. Check the tick before using it for playback. */
	public static Phase executedPhase(Entity entity) {
		return entity.level() instanceof ServerLevel level ? phase(LevelTickRateState.entityPhase(level, entity))
				: TimeFieldMirror.phase(entity);
	}

	@ApiStatus.Internal
	public static Phase phase(TimeFlowBudget.Phase phase) {
		return new Phase(phase.tick(), phase.executed(), phase.owed(), phase.totalExecuted());
	}

	@ApiStatus.Internal
	public static List<Visual> activeFor(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		TimeStopState stops = stops(level);
		if ((stops == null || stops.getInstances().isEmpty()) && !TimeFlowFields.hasFields(level.getServer())) return List.of();
		List<Visual> result = new ArrayList<>();
		TimeFlowFields.appendVisuals(player, result);
		if (stops != null) {
			for (Instance stop : stops.getInstances()) {
				if (!stop.isActive()) continue;
				Geometry shape = Geometry.square(stop.centerPos(), stop.chunkRange() <= 0 ? -1 : stop.chunkRange() - 1);
				long end = level.getGameTime() + stop.ticksLeft() - Math.min(stop.ticksPassed(), 0);
				result.add(new Visual(stop.standTypeId().orElse(STOP), null, stops.getMovementSegmentToken(stop),
						shape, 0, stops.getStartGameTime(stop), end, FADE_TICKS, stop.absolute(), false));
			}
		}
		return List.copyOf(result);
	}
}
