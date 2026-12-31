package rotp.core.subsystems.uniqueness;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry.Row;

/**
 * The creatures' side of {@link StandUniqueness}: which of them are Stand users as a player is one, and where they stand in
 * {@link CreatureStandRegistry}. A creature nobody has met yet ({@link AppearedStands#isUnmet}) is not in it: it keeps its
 * Stand from nobody and gives it up to whoever gets it.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class CreatureStands {
	private static final TransitionContext TAKEN = new TransitionContext(JojoMod.resLoc("stand_taken"), null);
	/** In a creature's own data: it has been on record. One without it comes from a world of before the rule. */
	private static final String RECORDED_KEY = "jojo_ripples:stand_recorded";
	private static boolean countInTests = true;

	private CreatureStands() {}

	/** Whether a creature's Stand is kept from others at all. */
	public static boolean count() {
		return countInTests && JojoModConfig.getCommonConfigInstance(false).mobsAvoidPlayerStands.get();
	}

	/** Game tests share one world, where every cell brings a creature with the Stand it needs. */
	@ApiStatus.Internal
	public static void setCountForTests(boolean count) {
		countInTests = count;
	}

	/** Whether the creature is a Stand user of its own: no copy, no likeness, no Stand itself. */
	public static boolean isCounted(@Nullable Entity entity) {
		return entity instanceof Mob && !(entity instanceof StandEntity) && !(entity instanceof StandUniquenessApi.ShowsAnothersStand)
				&& !LifeformCopies.isCopy(entity) && !GECreatedLifeformEffect.isBornWithStand(entity)
				&& !EntitySimulations.isSimulated(entity);
	}

	/** The Stands it has now, those of its extra slots too, by id. */
	static Set<ResourceLocation> standsOf(LivingEntity creature) {
		Set<ResourceLocation> stands = new LinkedHashSet<>();
		for (StandPower power : StandSlots.powers(creature)) {
			power.getStandInstance().map(StandInstance::getStandId).ifPresent(stands::add);
		}
		return stands;
	}

	static boolean isAmong(Set<ResourceLocation> stands, ResourceLocation standId, boolean exact) {
		ResourceLocation identity = exact ? standId : StandFamilies.identityOf(standId);
		return stands.stream().anyMatch(id -> !StandFamilies.isExempt(id) && identity.equals(exact ? id : StandFamilies.identityOf(id)));
	}

	/** A creature on record that has this Stand; null when there is none. */
	@Nullable
	static UUID holder(MinecraftServer server, ResourceLocation standId, Set<UUID> except, boolean exact) {
		for (Map.Entry<UUID, Row> entry : CreatureStandRegistry.get(server).rows().entrySet()) {
			if (!except.contains(entry.getKey()) && isAmong(entry.getValue().stands(), standId, exact)
					&& stillHas(server, entry.getKey(), entry.getValue(), standId, exact)) {
				return entry.getKey();
			}
		}
		return null;
	}

	/**
	 * A creature can be gone without a word (its chunk deleted, another mod, a command that writes its data): whoever is not
	 * where it was seen last while that place is loaded is taken off the record.
	 */
	private static boolean stillHas(MinecraftServer server, UUID id, Row row, ResourceLocation standId, boolean exact) {
		if (!server.isSameThread()) {
			return true;
		}
		if (find(server, id) instanceof Mob creature) {
			sync(creature);
			Row now = CreatureStandRegistry.get(server).row(id);
			return now != null && isAmong(now.stands(), standId, exact);
		}
		if (row.withPlayer()) {
			return true;
		}
		ServerLevel level = server.getLevel(row.dimension());
		int chunkX = SectionPos.blockToSectionCoord(row.lastSeen().getX());
		int chunkZ = SectionPos.blockToSectionCoord(row.lastSeen().getZ());
		if (level != null && (level.getChunkSource().getChunkNow(chunkX, chunkZ) == null
				|| !level.areEntitiesLoaded(ChunkPos.asLong(chunkX, chunkZ)))) {
			return true;
		}
		CreatureStandRegistry.get(server).put(id, null);
		return false;
	}

	@Nullable
	static Entity find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(id);
			if (entity != null) {
				return entity;
			}
		}
		return null;
	}

	public static boolean isInTheWorld(MinecraftServer server, UUID creature) {
		return find(server, creature) instanceof Mob;
	}

	/** An operator's word that this creature keeps its Stands from nobody any more. Null if it is not on record. */
	@Nullable
	public static Row release(MinecraftServer server, UUID creature) {
		CreatureStandRegistry registry = CreatureStandRegistry.get(server);
		Row released = registry.row(creature);
		registry.put(creature, null);
		return released;
	}

	/** Records the creature's Stands as they are now. Nothing for one that is not in the world yet: {@link #record} follows. */
	public static void sync(Mob creature) {
		// in a chunk that is shown again it is in the world without having been added to it anew
		if (creature.isAddedToLevel()
				|| creature.level() instanceof ServerLevel level && level.getEntity(creature.getUUID()) == creature) {
			record(creature);
		}
	}

	/** As {@link #sync}, for one that has been added to its level just now. */
	@ApiStatus.Internal
	public static void record(Mob creature) {
		// a creature's copy outside the world has its UUID: its row is not the copy's to change
		if (!(creature.level() instanceof ServerLevel level) || EntitySimulations.isSimulated(creature)) {
			return;
		}
		Set<ResourceLocation> stands = standsOf(creature);
		if (stands.isEmpty() || !creature.isAlive() || !isCounted(creature) || AppearedStands.isUnmet(creature)) {
			CreatureStandRegistry.get(level.getServer()).put(creature.getUUID(), null);
			return;
		}
		creature.getPersistentData().putBoolean(RECORDED_KEY, true);
		CreatureStandRegistry.get(level.getServer()).put(creature.getUUID(), Row.of(creature, stands));
		unmetGiveWay(creature, stands);
	}

	/** Whoever nobody has met goes without the Stand that somebody else has now. */
	static void unmetGiveWay(LivingEntity user, Iterable<ResourceLocation> stands) {
		if (count()) {
			stands.forEach(stand -> AppearedStandsData.giveWay(user.getServer(), stand, user.getUUID()));
		}
	}

	/** Its Stand is on no record, by a command, another mod or an operator's word: if somebody has it, it goes without. */
	private static void leaveWhatIsTaken(Mob creature, boolean fromItsChunk) {
		MinecraftServer server = creature.getServer();
		for (StandPower power : StandSlots.powers(creature)) {
			ResourceLocation stand = power.getStandInstance().map(StandInstance::getStandId).orElse(null);
			// a refusal (the Saint's Corpse) leaves it the Stand, and both have it
			if (stand != null && !StandFamilies.isExempt(stand) && (StandUniqueness.otherHolder(creature, stand, false) != null
					|| fromItsChunk && AppearedStandsData.isPlaceTaken(server, stand))) {
				StandPowerTransitions.clear(power, TAKEN);
			}
		}
	}

	// last: a creature another listener stops does not come
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onJoin(EntityJoinLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob creature)) {
			return;
		}
		if (!count() || standsOf(creature).isEmpty() || !isCounted(creature) || AppearedStands.isUnmet(creature)
				|| CreatureStandRegistry.get(level.getServer()).row(creature.getUUID()) != null) {
			return;
		}
		// one of before the rule that belongs to somebody keeps its Stand, as players do who share one
		if (!event.loadedFromDisk() || !CreatureBonds.isBonded(creature) || creature.getPersistentData().getBoolean(RECORDED_KEY)) {
			leaveWhatIsTaken(creature, event.loadedFromDisk());
		}
	}

	/** A creature that is loaded when the server stops is told of by nobody: the record always knows its chunk. */
	@SubscribeEvent
	public static void onSectionEntered(EntityEvent.EnteringSection event) {
		if (event.didChunkChange() && event.getEntity() instanceof Mob creature && creature.level() instanceof ServerLevel level) {
			CreatureStandRegistry registry = CreatureStandRegistry.get(level.getServer());
			Row row = registry.row(creature.getUUID());
			if (row != null) {
				registry.put(creature.getUUID(), Row.of(creature, row.stands()));
			}
		}
	}

	/** As its chunk is unloaded this comes while the game has not said yet that it is removed. */
	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob creature)) {
			return;
		}
		CreatureStandRegistry registry = CreatureStandRegistry.get(level.getServer());
		Row row = registry.row(creature.getUUID());
		if (row != null) {
			Entity.RemovalReason reason = creature.getRemovalReason();
			registry.put(creature.getUUID(), reason != null && reason.shouldDestroy() ? null : Row.of(creature, row.stands()));
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeath(LivingDeathEvent event) {
		if (event.getEntity() instanceof Mob creature) {
			sync(creature);
		}
	}
}
