package rotp.core.api.time;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerFlightTransit;
import rotp.core.api.time.TimeFields.Geometry;
import rotp.core.api.time.TimeFields.Shape;
import rotp.core.api.time.TimeFields.Visual;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;
import rotp.core.subsystems.time.TimeFlowPlayerActions;
import rotp.core.subsystems.timestop.TimeStopScheduledTickHold;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Runtime time-flow fields, installed and updated by add-ons on the logical server thread. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class TimeFlowFields {
	/** A stopped local clock, distinct from a combat time-stop segment. */
	public static final float STILL_RATE = 0.0F;
	/** Lowest supported moving rate. */
	public static final float MIN_RATE = 1.0F / 40.0F;
	public static final float MAX_RATE = EntityTimeRates.MAX_RATE;
	public static final ResourceLocation OWNER = JojoMod.resLoc("time_flow_fields");

	private static final Map<MinecraftServer, ServerFields> SERVERS = new ConcurrentHashMap<>();
	private static final double STOP_DISTANCE_SQUARED = 0.003 * 0.003;
	private static final int STOP_TICKS = 10;
	private static final int MOVING_TICKS = 2;
	private static final int CLIP_TICKS = 20;

	private TimeFlowFields() {}

	/** Chunk coordinates only. A scope check must not load a chunk or mutate a field. */
	@FunctionalInterface
	public interface Scope {
		boolean covers(ServerLevel level, int chunkX, int chunkZ);

		static Scope area(ResourceKey<Level> dimension, ChunkPos center, int radiusChunks) {
			Objects.requireNonNull(dimension, "dimension");
			Objects.requireNonNull(center, "center");
			if (radiusChunks < 0) {
				throw new IllegalArgumentException("Negative time-flow radius");
			}
			return new Region(dimension, Geometry.square(center, radiusChunks));
		}

		static Scope dimension(ResourceKey<Level> dimension) {
			return new Region(Objects.requireNonNull(dimension), Geometry.square(ChunkPos.ZERO, -1));
		}

		static Scope universe() {
			return new Region(null, Geometry.square(ChunkPos.ZERO, -1));
		}

		/** Exact, possibly disconnected chunks, packed with ChunkPos.asLong. */
		static Scope chunks(ResourceKey<Level> dimension, Set<Long> chunks) {
			return new Region(Objects.requireNonNull(dimension), Geometry.chunks(chunks));
		}

		/** The chunks intersecting a horizontal arena in block coordinates. */
		static Scope realmCircle(ResourceKey<Level> dimension, double centerX, double centerZ, double radiusBlocks) {
			return new Region(Objects.requireNonNull(dimension),
					new Geometry(Shape.REALM_CIRCLE, centerX, centerZ, radiusBlocks, Set.of()));
		}
	}

	private record Region(@Nullable ResourceKey<Level> dimension, Geometry geometry) implements Scope {
		@Override
		public boolean covers(ServerLevel level, int x, int z) {
			return (dimension == null || dimension.equals(level.dimension())) && geometry.covers(x, z);
		}
	}

	/** Zero holds world work throughout the scope. The entity predicate applies only to subjects, including at zero. */
	public record Field(ResourceLocation source, Scope scope, float rate, Predicate<Entity> affectsEntity,
			@Nullable Thought thought) {
		public Field(ResourceLocation source, Scope scope, float rate, Predicate<Entity> affectsEntity) {
			this(source, scope, rate, affectsEntity, null);
		}

		public Field {
			Objects.requireNonNull(source, "source");
			Objects.requireNonNull(scope, "scope");
			Objects.requireNonNull(affectsEntity, "affectsEntity");
			if (!validFieldRate(rate)) {
				throw new IllegalArgumentException("Unsupported time-flow rate: " + rate);
			}
		}
	}

	static boolean validFieldRate(float rate) {
		return rate == STILL_RATE || rate >= MIN_RATE && rate <= MAX_RATE;
	}

	public record ThoughtStage(float progress, float rate) {
		public ThoughtStage {
			if (!(progress >= 0.0F && progress <= 1.0F
					&& rate >= MIN_RATE && rate < 1.0F)) {
				throw new IllegalArgumentException("Invalid thought stage");
			}
		}
	}

	/** The trigger's progress and the thresholds supplied by the ability. The selected stage replaces the field's
	 * base rate for eligible other living entities while the trigger is still. */
	public record Thought(UUID trigger, float progress, List<ThoughtStage> stages, Predicate<Entity> affectsOther) {
		public Thought {
			Objects.requireNonNull(trigger, "trigger");
			Objects.requireNonNull(affectsOther, "affectsOther");
			stages = List.copyOf(stages);
			if (!(progress >= 0.0F && progress <= 1.0F) || stages.isEmpty()) {
				throw new IllegalArgumentException("Invalid thought progress or empty stages");
			}
			float previous = -1.0F;
			for (ThoughtStage stage : stages) {
				if (stage.progress <= previous) {
					throw new IllegalArgumentException("Thought stages must have increasing thresholds");
				}
				previous = stage.progress;
			}
		}

		public float rate() {
			for (int i = stages.size() - 1; i >= 0; i--) {
				ThoughtStage stage = stages.get(i);
				if (progress >= stage.progress) {
					return stage.rate;
				}
			}
			return EntityTimeRates.NO_RATE;
		}
	}

	public static UUID add(MinecraftServer server, Field field) {
		requireServerThread(server);
		Objects.requireNonNull(field, "field");
		UUID id = UUID.randomUUID();
		ServerFields state = SERVERS.computeIfAbsent(server, key -> new ServerFields());
		state.fields.put(id, field);
		state.starts.put(id, server.overworld().getGameTime());
		state.changed(server);
		return id;
	}

	public static boolean update(MinecraftServer server, UUID id, Field field) {
		requireServerThread(server);
		Objects.requireNonNull(field, "field");
		ServerFields state = SERVERS.get(server);
		if (state == null || state.fields.replace(id, field) == null) return false;
		state.changed(server);
		return true;
	}

	public static boolean remove(MinecraftServer server, UUID id) {
		requireServerThread(server);
		ServerFields state = SERVERS.get(server);
		if (state == null || state.fields.remove(id) == null) {
			return false;
		}
		state.starts.remove(id);
		if (state.fields.isEmpty()) {
			SERVERS.remove(server);
		}
		state.changed(server);
		return true;
	}

	public static boolean hasFields(MinecraftServer server) {
		return SERVERS.containsKey(server);
	}

	// A client of a remote server keeps no field: what it was told of one counts.
	static boolean hasAnyFields() {
		return !SERVERS.isEmpty() || TimeFlowPlayerActions.syncedRatesSeen();
	}

	public static void resetMovementInput(ServerPlayer player) {
		ServerFields state = SERVERS.get(player.serverLevel().getServer());
		if (state != null) {
			state.triggers.remove(player.getUUID());
			if (player.getUUID().equals(state.activeTrigger)) {
				state.activeTrigger = null;
			}
		}
	}

	/** The one trigger currently allowed to slow other beings on this server. */
	@Nullable
	public static UUID activeThoughtTrigger(MinecraftServer server) {
		ServerFields state = SERVERS.get(server);
		return state == null ? null : state.activeTrigger;
	}

	/** Whether any still field holds this chunk's world work. No chunk is loaded. */
	public static boolean isStill(ServerLevel level, ChunkPos chunk) {
		if (SERVERS.isEmpty()) return false;
		ServerFields state = SERVERS.get(level.getServer());
		return state != null && state.stillAt(level, chunk, null, null);
	}

	/** Server-side still-field membership after subject selection and field-local exemptions. */
	public static boolean isStill(Entity entity) {
		if (SERVERS.isEmpty() || !(entity.level() instanceof ServerLevel level)) return false;
		ServerFields state = SERVERS.get(level.getServer());
		if (state == null || !state.hasStill) return false;
		Entity subject = EntityTimeRates.timeSubject(entity);
		return subject.level() instanceof ServerLevel world && state.stillAt(world, subject.chunkPosition(), subject, null);
	}

	static boolean sampleStill(Entity entity, Entity subject, TimeFields.Selection selected) {
		ServerFields state = SERVERS.get(selected.level.getServer());
		if (state == null || !state.hasStill) return false;
		return subject == entity ? state.stillAt(selected.level, selected.chunk, subject, selected)
				: subject.level() instanceof ServerLevel level && state.stillAt(level, subject.chunkPosition(), subject, selected);
	}

	/** Effective answer from fields alone, or NO_RATE when none affects this entity. */
	public static float entityRate(Entity entity) {
		entity = EntityTimeRates.timeSubject(entity);
		return entity.level() instanceof ServerLevel level
				? resolve(level, entity.chunkPosition().x, entity.chunkPosition().z, entity)
				: EntityTimeRates.NO_RATE;
	}

	static float chunkRate(ServerLevel level, int chunkX, int chunkZ) {
		return resolve(level, chunkX, chunkZ, null);
	}

	private static float resolve(ServerLevel level, int chunkX, int chunkZ, @Nullable Entity entity) {
		return resolve(level, chunkX, chunkZ, entity, null);
	}

	static float resolve(ServerLevel level, int chunkX, int chunkZ, @Nullable Entity entity,
			@Nullable TimeFields.Selection selected) {
		ServerFields state = SERVERS.get(level.getServer());
		float slowest = Float.POSITIVE_INFINITY;
		if (state != null) {
			for (var entry : state.fields.entrySet()) {
				Field field = entry.getValue();
				if (!field.scope.covers(level, chunkX, chunkZ)) continue;
				float candidate = entity == null ? field.rate : rateFor(state, field, entity);
				if (candidate < slowest) {
					slowest = candidate;
					if (selected != null) {
						selected.source = field.source;
						selected.fieldId = entry.getKey();
					}
				}
			}
		}
		return slowest == Float.POSITIVE_INFINITY ? LevelTimeRates.NO_RATE : slowest;
	}

	private static float rateFor(ServerFields state, Field field, Entity entity) {
		if (field.rate == STILL_RATE) return field.affectsEntity.test(entity) ? STILL_RATE : EntityTimeRates.NO_RATE;
		Thought thought = field.thought;
		Trigger trigger = thought != null && thought.trigger.equals(state.activeTrigger)
				? state.triggers.get(thought.trigger) : null;
		if (trigger != null && trigger.inScope(field.scope) && entity instanceof LivingEntity
				&& !thought.trigger.equals(entity.getUUID()) && thought.affectsOther.test(entity)) {
			float thoughtRate = thought.rate();
			if (!Float.isNaN(thoughtRate)) return thoughtRate;
		}
		return field.affectsEntity.test(entity) ? field.rate : EntityTimeRates.NO_RATE;
	}

	static void appendVisuals(ServerPlayer viewer, List<Visual> result) {
		ServerLevel level = viewer.serverLevel();
		ServerFields state = SERVERS.get(level.getServer());
		if (state == null) return;
		int tick = level.getServer().getTickCount();
		state.fields.forEach((id, field) -> {
			Geometry geometry;
			if (field.scope instanceof Region region && region.geometry.chunks().size() <= 8192) {
				if (region.dimension != null && !level.dimension().equals(region.dimension)) return;
				geometry = region.geometry;
			}
			else {
				geometry = state.clip(viewer, level, id, field, tick);
				if (geometry == null) return;
			}
			result.add(new Visual(field.source, id, 0, geometry, field.rate, state.starts.get(id), Long.MAX_VALUE,
					TimeFields.FADE_TICKS, false, false));
		});
	}

	private static void requireServerThread(MinecraftServer server) {
		if (!server.isSameThread()) {
			throw new IllegalStateException("Time-flow fields must be changed on the server thread");
		}
	}

	@SubscribeEvent
	public static void serverStopped(ServerStoppedEvent event) {
		SERVERS.remove(event.getServer());
	}

	@SubscribeEvent
	public static void serverTick(ServerTickEvent.Post event) {
		MinecraftServer server = event.getServer();
		ServerFields state = SERVERS.get(server);
		if (state != null) {
			state.sample(server);
		}
	}

	@SubscribeEvent
	public static void playerLeft(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			resetMovementInput(player);
			ServerFields state = SERVERS.get(player.server);
			if (state != null) state.clips.remove(player);
		}
	}

	@SubscribeEvent
	public static void playerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			resetMovementInput(player);
		}
	}

	private record Clip(Field field, ResourceKey<Level> dimension, ChunkTrackingView view, ChunkPos here, int tick,
			@Nullable Geometry geometry) {}

	private static final class ServerFields {
		private final Map<UUID, Field> fields = new LinkedHashMap<>();
		private final Map<UUID, Long> starts = new LinkedHashMap<>();
		private final Map<UUID, Trigger> triggers = new LinkedHashMap<>();
		// What each viewer is shown of an opaque scope, kept while the field, the level and the viewer's tracking view
		// stay the same, and for at most a second: such a scope can change its membership without a new Field record.
		private final Map<ServerPlayer, Map<UUID, Clip>> clips = new WeakHashMap<>();
		@Nullable private UUID activeTrigger;
		private boolean hasStill;

		private void changed(MinecraftServer server) {
			hasStill = fields.values().stream().anyMatch(field -> field.rate == STILL_RATE);
			for (Map<UUID, Clip> own : clips.values()) {
				own.entrySet().removeIf(entry -> fields.get(entry.getKey()) != entry.getValue().field);
			}
			TimeStopScheduledTickHold.ratesChanged(server);
		}

		@Nullable
		private Geometry clip(ServerPlayer viewer, ServerLevel level, UUID id, Field field, int tick) {
			ChunkTrackingView view = viewer.getChunkTrackingView();
			ChunkPos here = viewer.chunkPosition();
			Map<UUID, Clip> own = clips.computeIfAbsent(viewer, key -> new HashMap<>());
			Clip clip = own.get(id);
			if (clip != null && clip.field == field && clip.dimension.equals(level.dimension()) && clip.view.equals(view)
					&& clip.here.equals(here) && tick - clip.tick >= 0 && tick - clip.tick < CLIP_TICKS) {
				return clip.geometry;
			}
			// A custom scope is opaque. Never infer a radius from it or request a chunk from the level.
			Set<Long> chunks = new HashSet<>();
			view.forEach(chunk -> {
				if (field.scope.covers(level, chunk.x, chunk.z)) chunks.add(chunk.toLong());
			});
			if (field.scope.covers(level, here.x, here.z)) chunks.add(here.toLong());
			Geometry geometry = chunks.isEmpty() ? null : Geometry.chunks(chunks);
			own.put(id, new Clip(field, level.dimension(), view, here, tick, geometry));
			return geometry;
		}

		private boolean stillAt(ServerLevel level, ChunkPos chunk, @Nullable Entity subject,
				@Nullable TimeFields.Selection selected) {
			if (!hasStill) return false;
			for (var entry : fields.entrySet()) {
				Field field = entry.getValue();
				if (field.rate != STILL_RATE || !field.scope.covers(level, chunk.x, chunk.z)
						|| subject != null && !field.affectsEntity.test(subject)) continue;
				if (selected != null) {
					selected.source = field.source;
					selected.fieldId = entry.getKey();
				}
				return true;
			}
			return false;
		}

		private void sample(MinecraftServer server) {
			int tick = server.getTickCount();
			for (Field field : fields.values()) {
				Thought thought = field.thought;
				if (field.rate == STILL_RATE || thought == null) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(thought.trigger);
				if (player == null || !player.isAlive()
						|| !field.scope.covers(player.serverLevel(), player.chunkPosition().x, player.chunkPosition().z)) {
					continue;
				}
				Trigger trigger = triggers.get(thought.trigger);
				if (trigger == null || trigger.player != player) {
					trigger = new Trigger(player);
					trigger.sampleTick = tick;
					triggers.put(thought.trigger, trigger);
				}
				if (trigger.sampleTick != tick) {
					trigger.sampleTick = tick;
					trigger.sample();
				}
			}
			triggers.values().removeIf(trigger -> trigger.sampleTick != tick);
			UUID next = null;
			for (Field field : fields.values()) {
				Thought thought = field.thought;
				if (field.rate == STILL_RATE || thought == null || Float.isNaN(thought.rate())) {
					continue;
				}
				Trigger trigger = triggers.get(thought.trigger);
				if (trigger == null || !trigger.tracker.still || !trigger.inScope(field.scope)) {
					continue;
				}
				if (thought.trigger.equals(activeTrigger)) {
					return;
				}
				if (next == null) {
					next = thought.trigger;
				}
			}
			activeTrigger = next;
		}
	}

	/**
	 * Whether a player counts as still, from one sample a tick. Still begins after {@link #STOP_TICKS} ticks without moving
	 * and ends after {@link #MOVING_TICKS} ticks of moving. Moving is a displacement or a movement input: pressing against a
	 * wall moves nobody, and is still not standing still.
	 */
	static final class StillTracker {
		private boolean still;
		private int consecutive;

		void update(double distanceSquared, boolean movingInput) {
			boolean moved = distanceSquared > STOP_DISTANCE_SQUARED || movingInput;
			boolean qualifies = still ? moved : !moved && distanceSquared < STOP_DISTANCE_SQUARED;
			consecutive = qualifies ? consecutive + 1 : 0;
			if (consecutive >= (still ? MOVING_TICKS : STOP_TICKS)) {
				still = !still;
				consecutive = 0;
			}
		}

		boolean still() {
			return still;
		}
	}

	private static final class Trigger {
		private final ServerPlayer player;
		private double x;
		private double y;
		private double z;
		private int sampleTick = Integer.MIN_VALUE;
		private final StillTracker tracker = new StillTracker();

		private Trigger(ServerPlayer player) {
			this.player = player;
			x = player.getX();
			y = player.getY();
			z = player.getZ();
		}

		private void sample() {
			double dx = player.getX() - x;
			double dy = player.getY() - y;
			double dz = player.getZ() - z;
			// a fall is movement too, input or not
			Vec3 transit = PlayerFlightTransit.displacement(player);
			double distance = transit != null ? transit.lengthSqr() : dx * dx + dy * dy + dz * dz;
			x = player.getX();
			y = player.getY();
			z = player.getZ();
			PlayerMovementInputData input = PlayerMovementInputData.get(player);
			boolean moving = input.left != 0.0F || input.forward != 0.0F || input.jumping
					|| input.shiftKeyDown && (player.isInWater() || player.getAbilities().flying);
			tracker.update(distance, moving);
		}

		private boolean inScope(Scope scope) {
			ChunkPos chunk = player.chunkPosition();
			return scope.covers(player.serverLevel(), chunk.x, chunk.z);
		}
	}
}
