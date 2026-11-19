package rotp.core.client.phantom;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.customobjects.PhantomCarrierEntity;
import rotp.core.init.ModEntityTypes;

/**
 * The phantoms of one moment on the client that is shown it (a copy of King Crimson's Epitaph phantom world, one per
 * moment): real client entities of their own types, made by the packets of the moment's clip and kept here, outside the
 * level, so that the body with the same id stays what it is. Each has a carrier in the level, an entity with an id of its
 * own, through which it is drawn.
 */
@OnlyIn(Dist.CLIENT)
final class PhantomWorld {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Carriers have ids no server entity has, counted down from here (King Crimson's are counted from -0x48000000). */
	private static final int CARRIER_ID_BASE = -0x58000000;
	private static int nextCarrierId = CARRIER_ID_BASE;

	private final ClientLevel level;
	@Nullable
	private final GameProfile profile;
	private final Int2ObjectLinkedOpenHashMap<Entity> puppets = new Int2ObjectLinkedOpenHashMap<>();
	private final Map<UUID, Entity> byUuid = new HashMap<>();
	private final Int2IntOpenHashMap carriers = new Int2IntOpenHashMap();
	private boolean failureLogged;
	@Nullable
	private LevelEntityGetter<Entity> over;
	@Nullable
	private LevelEntityGetter<Entity> overWhat;

	PhantomWorld(ClientLevel level, @Nullable GameProfile profile) {
		this.level = level;
		this.profile = profile;
	}

	ClientLevel level() {
		return level;
	}

	boolean isEmpty() {
		return puppets.isEmpty();
	}

	boolean isPuppet(@Nullable Entity entity) {
		return entity != null && puppets.get(entity.getId()) == entity;
	}

	/** An entity a packet of the clip made: it is a phantom, kept here and never added to the level. */
	void add(Entity puppet) {
		remove(puppet.getId());
		PhantomMark.mark(puppet);
		puppets.put(puppet.getId(), puppet);
		byUuid.put(puppet.getUUID(), puppet);
		puppet.onAddedToLevel();
		PhantomCarrierEntity carrier = ModEntityTypes.PHANTOM_CARRIER.get().create(level);
		if (carrier != null) {
			int id = nextCarrierId--;
			carrier.setId(id);
			carrier.carry(puppet);
			carriers.put(puppet.getId(), id);
			outside(() -> level.addEntity(carrier));
		}
	}

	/**
	 * The packet that would add a player, from the clip: the phantom of a human, made from the moment's game profile.
	 * Without a profile there is nobody to draw.
	 */
	void addHuman(ClientboundAddEntityPacket packet) {
		if (profile == null) {
			return;
		}
		PhantomRemotePlayer puppet = new PhantomRemotePlayer(level, profile);
		puppet.recreateFromPacket(packet);
		add(puppet);
	}

	void remove(int id) {
		Entity puppet = puppets.remove(id);
		if (puppet == null) {
			return;
		}
		byUuid.remove(puppet.getUUID(), puppet);
		puppet.setRemoved(Entity.RemovalReason.DISCARDED);
		puppet.onClientRemoval();
		if (carriers.containsKey(id)) {
			int carrier = carriers.remove(id);
			outside(() -> level.removeEntity(carrier, Entity.RemovalReason.DISCARDED));
		}
	}

	void clear() {
		for (int id : puppets.keySet().toIntArray()) {
			remove(id);
		}
	}

	/** One tick of every phantom, as the level ticks an entity it holds. */
	void tick() {
		for (Entity puppet : List.copyOf(puppets.values())) {
			if (puppet.isRemoved() || puppet.isPassenger()) {
				continue;
			}
			try {
				puppet.setOldPosAndRot();
				puppet.tickCount++;
				puppet.tick();
				for (Entity rider : List.copyOf(puppet.getPassengers())) {
					ride(puppet, rider);
				}
			}
			catch (RuntimeException failure) {
				drop(puppet, failure);
			}
		}
	}

	/** The phantoms stand still at their last pose: their old place is their place. */
	void rest() {
		for (Entity puppet : puppets.values()) {
			puppet.setOldPosAndRot();
		}
	}

	private void ride(Entity vehicle, Entity rider) {
		if (rider.isRemoved() || rider.getVehicle() != vehicle) {
			rider.stopRiding();
			return;
		}
		if (!isPuppet(rider)) {
			return;
		}
		rider.setOldPosAndRot();
		rider.tickCount++;
		rider.rideTick();
		for (Entity above : List.copyOf(rider.getPassengers())) {
			ride(rider, above);
		}
	}

	// A phantom whose tick or packet throws is taken out; the others and the game go on.
	void drop(Entity puppet, RuntimeException failure) {
		if (!failureLogged) {
			failureLogged = true;
			LOGGER.warn("A phantom of a {} failed on the client and is not shown further", puppet.getType().toShortString(), failure);
		}
		remove(puppet.getId());
	}

	// The level is touched for the carriers alone, and as the level, not as the phantoms' world.
	private static void outside(Runnable work) {
		boolean active = PhantomContext.active;
		boolean applying = PhantomContext.applying;
		PhantomContext.active = false;
		PhantomContext.applying = false;
		try {
			work.run();
		}
		finally {
			PhantomContext.active = active;
			PhantomContext.applying = applying;
		}
	}

	/**
	 * What the level answers while the phantoms are handled: by id and by UUID a phantom before the entity of the world; in
	 * a box or by type the phantoms alone, which are each other's world. While packets are applied nothing of the world is
	 * answered at all: a packet that names no phantom must find nothing to act on.
	 */
	LevelEntityGetter<Entity> over(LevelEntityGetter<Entity> world) {
		if (over == null || overWhat != world) {
			over = combined(world);
			overWhat = world;
		}
		return over;
	}

	private LevelEntityGetter<Entity> combined(LevelEntityGetter<Entity> world) {
		return new LevelEntityGetter<>() {
			@Nullable
			@Override
			public Entity get(int id) {
				Entity puppet = puppets.get(id);
				return puppet != null || PhantomContext.applying ? puppet : world.get(id);
			}

			@Nullable
			@Override
			public Entity get(UUID uuid) {
				Entity puppet = byUuid.get(uuid);
				return puppet != null || PhantomContext.applying ? puppet : world.get(uuid);
			}

			@Override
			public Iterable<Entity> getAll() {
				return new ArrayList<>(puppets.values());
			}

			@Override
			public <U extends Entity> void get(EntityTypeTest<Entity, U> test, AbortableIterationConsumer<U> consumer) {
				for (Entity puppet : new ArrayList<>(puppets.values())) {
					U cast = test.tryCast(puppet);
					if (cast != null && consumer.accept(cast).shouldAbort()) {
						return;
					}
				}
			}

			@Override
			public void get(AABB boundingBox, Consumer<Entity> consumer) {
				for (Entity puppet : new ArrayList<>(puppets.values())) {
					if (puppet.getBoundingBox().intersects(boundingBox)) {
						consumer.accept(puppet);
					}
				}
			}

			@Override
			public <U extends Entity> void get(EntityTypeTest<Entity, U> test, AABB bounds, AbortableIterationConsumer<U> consumer) {
				for (Entity puppet : new ArrayList<>(puppets.values())) {
					if (puppet.getBoundingBox().intersects(bounds)) {
						U cast = test.tryCast(puppet);
						if (cast != null && consumer.accept(cast).shouldAbort()) {
							return;
						}
					}
				}
			}
		};
	}
}
