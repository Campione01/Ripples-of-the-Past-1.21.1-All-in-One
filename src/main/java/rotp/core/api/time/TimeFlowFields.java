package rotp.core.api.time;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerFlightTransit;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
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
	/** Lowest supported active rate. Stopped time uses its own API. */
	public static final float MIN_RATE = 1.0F / 40.0F;
	public static final float MAX_RATE = EntityTimeRates.MAX_RATE;
	public static final ResourceLocation OWNER = JojoMod.resLoc("time_flow_fields");

	private static final Map<MinecraftServer, ServerFields> SERVERS = new ConcurrentHashMap<>();
	private static final double STOP_DISTANCE_SQUARED = 0.003 * 0.003;
	private static final int STOP_TICKS = 10;
	private static final int MOVING_TICKS = 2;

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
			return (level, x, z) -> level.dimension().equals(dimension)
					&& Math.abs((long) x - center.x) <= radiusChunks
					&& Math.abs((long) z - center.z) <= radiusChunks;
		}

		static Scope dimension(ResourceKey<Level> dimension) {
			Objects.requireNonNull(dimension, "dimension");
			return (level, x, z) -> level.dimension().equals(dimension);
		}

		static Scope universe() {
			return (level, x, z) -> true;
		}
	}

	/** The entity predicate selects affected entities inside the scope. False is a field-local exemption. */
	public record Field(ResourceLocation source, Scope scope, float rate, Predicate<Entity> affectsEntity,
			@Nullable Thought thought) {
		public Field(ResourceLocation source, Scope scope, float rate, Predicate<Entity> affectsEntity) {
			this(source, scope, rate, affectsEntity, null);
		}

		public Field {
			Objects.requireNonNull(source, "source");
			Objects.requireNonNull(scope, "scope");
			Objects.requireNonNull(affectsEntity, "affectsEntity");
			if (!Float.isFinite(rate) || rate < MIN_RATE || rate > MAX_RATE) {
				throw new IllegalArgumentException("Unsupported time-flow rate: " + rate);
			}
		}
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
		SERVERS.computeIfAbsent(server, key -> new ServerFields()).fields.put(id, field);
		return id;
	}

	public static boolean update(MinecraftServer server, UUID id, Field field) {
		requireServerThread(server);
		Objects.requireNonNull(field, "field");
		ServerFields state = SERVERS.get(server);
		return state != null && state.fields.replace(id, field) != null;
	}

	public static boolean remove(MinecraftServer server, UUID id) {
		requireServerThread(server);
		ServerFields state = SERVERS.get(server);
		if (state == null || state.fields.remove(id) == null) {
			return false;
		}
		if (state.fields.isEmpty()) {
			SERVERS.remove(server);
		}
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
		ServerFields state = SERVERS.get(level.getServer());
		float slowest = Float.POSITIVE_INFINITY;
		if (state != null) {
			for (Field field : state.fields.values()) {
				if (!field.scope.covers(level, chunkX, chunkZ)) {
					continue;
				}
				if (entity == null) {
					slowest = Math.min(slowest, field.rate);
					continue;
				}
				Thought thought = field.thought;
				Trigger trigger = thought != null && thought.trigger.equals(state.activeTrigger)
						? state.triggers.get(thought.trigger) : null;
				if (trigger != null && trigger.inScope(field.scope) && entity instanceof LivingEntity
						&& !thought.trigger.equals(entity.getUUID()) && thought.affectsOther.test(entity)) {
					float thoughtRate = thought.rate();
					if (!Float.isNaN(thoughtRate)) {
						slowest = Math.min(slowest, thoughtRate);
						continue;
					}
				}
				if (field.affectsEntity.test(entity)) {
					slowest = Math.min(slowest, field.rate);
				}
			}
		}
		return slowest == Float.POSITIVE_INFINITY ? LevelTimeRates.NO_RATE : slowest;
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
		}
	}

	@SubscribeEvent
	public static void playerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			resetMovementInput(player);
		}
	}

	private static final class ServerFields {
		private final Map<UUID, Field> fields = new LinkedHashMap<>();
		private final Map<UUID, Trigger> triggers = new LinkedHashMap<>();
		@Nullable private UUID activeTrigger;

		private void sample(MinecraftServer server) {
			int tick = server.getTickCount();
			for (Field field : fields.values()) {
				Thought thought = field.thought;
				if (thought == null) {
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
				if (thought == null || Float.isNaN(thought.rate())) {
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
		private double z;
		private int sampleTick = Integer.MIN_VALUE;
		private final StillTracker tracker = new StillTracker();

		private Trigger(ServerPlayer player) {
			this.player = player;
			x = player.getX();
			z = player.getZ();
		}

		private void sample() {
			double dx = player.getX() - x;
			double dz = player.getZ() - z;
			Vec3 transit = PlayerFlightTransit.displacement(player);
			double distance = transit != null ? transit.horizontalDistanceSqr() : dx * dx + dz * dz;
			x = player.getX();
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
