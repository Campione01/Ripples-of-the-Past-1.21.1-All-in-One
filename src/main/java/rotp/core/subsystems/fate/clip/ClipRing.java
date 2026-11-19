package rotp.core.subsystems.fate.clip;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import rotp.core.api.fate.FateClip;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * For each creature and player, what its tracker told in the last {@link FateClip#TICKS_BEFORE} ticks: where it was
 * when it moved or turned, and the packets about how it looks. Fed from the one place every tracked entity's updates
 * pass, watched or not, and only while a ledger records. A movement is kept as the place it led to, so a clip does
 * not depend on where the tracker last sent the entity to.
 */
public final class ClipRing {
	/** Whether any ledger wants clips. Read by the tracker's hook before anything else. */
	public static volatile boolean active;

	private static final int BYTES_PER_ENTRY = 48;
	private static final int PURGE_TICKS = 200;

	private static final class Ring {
		private final ArrayDeque<FateClip.Frame> frames = new ArrayDeque<>();
		private long lastTick;
		private long poseTick = Long.MIN_VALUE;
		/** The last place that left the ring: where the entity stood before the ring's first frame. */
		@Nullable private FateClip.Pose base;
		/** Clips taken at a node and still filled on. */
		@Nullable private List<Open> open;
	}

	private record Open(FateClip clip, long nodeTick) {}

	private final Int2ObjectOpenHashMap<Ring> rings = new Int2ObjectOpenHashMap<>();
	private long tick;
	private int entries;

	/** From the tracker: a packet about the entity is on its way to whoever watches it. */
	public void packet(Entity entity, Packet<?> packet) {
		if (!(entity instanceof Mob) && !(entity instanceof Player)) {
			return;
		}
		if (packet instanceof ClientboundBundlePacket bundle) {
			for (Packet<?> part : bundle.subPackets()) {
				packet(entity, part);
			}
			return;
		}
		boolean movement = packet instanceof ClientboundMoveEntityPacket || packet instanceof ClientboundTeleportEntityPacket
				|| packet instanceof ClientboundRotateHeadPacket;
		if (!movement && !(packet instanceof ClientboundSetEntityDataPacket) && !(packet instanceof ClientboundSetEquipmentPacket)
				&& !(packet instanceof ClientboundAnimatePacket) && !(packet instanceof ClientboundHurtAnimationPacket)
				&& !(packet instanceof ClientboundDamageEventPacket) && !(packet instanceof ClientboundEntityEventPacket)) {
			// velocity among them: the client works a phantom's motion out of its places
			return;
		}
		Ring ring = rings.get(entity.getId());
		if (ring == null) {
			ring = new Ring();
			rings.put(entity.getId(), ring);
			if (movement) {
				// where it stood until now, which nothing told the ring
				ring.base = new FateClip.Pose(entity.xo, entity.yo, entity.zo, entity.yRotO, entity.xRotO, entity.getYHeadRot(),
						entity.onGround());
			}
		}
		ring.lastTick = tick;
		if (movement) {
			if (ring.poseTick == tick) {
				return;
			}
			ring.poseTick = tick;
			add(ring, new FateClip.Frame(0, pose(entity), null));
		}
		else {
			add(ring, new FateClip.Frame(0, null, packet));
		}
	}

	// a frame's tick is the ring's own clock while it is in the ring; a clip gets it relative to its node
	private void add(Ring ring, FateClip.Frame frame) {
		FateClip.Frame stamped = new FateClip.Frame((int) tick, frame.pose(), frame.packet());
		ring.frames.addLast(stamped);
		entries++;
		if (ring.open != null) {
			for (Open open : ring.open) {
				open.clip().add(new FateClip.Frame((int) (tick - open.nodeTick()), frame.pose(), frame.packet()));
			}
		}
		while (!ring.frames.isEmpty() && tick - ring.frames.peekFirst().tick() > FateClip.TICKS_BEFORE) {
			FateClip.Frame left = ring.frames.pollFirst();
			if (left.pose() != null) {
				ring.base = left.pose();
			}
			entries--;
		}
	}

	public static FateClip.Pose pose(Entity entity) {
		return new FateClip.Pose(entity.getX(), entity.getY(), entity.getZ(), entity.getYRot(), entity.getXRot(),
				entity.getYHeadRot(), entity.onGround());
	}

	/** The subject's moments up to now, as a clip that is filled on for the ticks after. */
	public FateClip take(LivingEntity subject) {
		Ring ring = rings.get(subject.getId());
		if (ring == null) {
			ring = new Ring();
			ring.lastTick = tick;
			rings.put(subject.getId(), ring);
		}
		FateClip clip = clip(subject, ring);
		if (ring.open == null) {
			ring.open = new ArrayList<>(1);
		}
		ring.open.add(new Open(clip, tick));
		return clip;
	}

	/** The subject's moments up to now and nothing after: the clip of a result that is settled now and not dealt. */
	public FateClip snapshot(LivingEntity subject) {
		FateClip clip = clip(subject, rings.get(subject.getId()));
		clip.close();
		return clip;
	}

	private FateClip clip(LivingEntity subject, @Nullable Ring ring) {
		List<FateClip.Frame> before = new ArrayList<>();
		FateClip.Pose start = null;
		if (ring != null) {
			start = ring.base;
			for (FateClip.Frame frame : ring.frames) {
				int relative = (int) (frame.tick() - tick);
				if (relative < -FateClip.TICKS_BEFORE) {
					// not yet pushed out by a newer frame: the last such place is where the clip begins
					if (frame.pose() != null) {
						start = frame.pose();
					}
					continue;
				}
				before.add(new FateClip.Frame(relative, frame.pose(), frame.packet()));
				if (start == null && frame.pose() != null) {
					start = frame.pose();
				}
			}
		}
		FateClip.Pose now = pose(subject);
		return new FateClip(subject.getType(), subject.getId(), subject.getUUID(),
				subject instanceof ServerPlayer player ? player.getGameProfile() : null, subject.level().dimension(),
				start != null ? start : now, now, startData(subject), before);
	}

	// A death's node is taken when the subject is dead already. His phantom must live through the ticks before: the
	// health and the pose of the dead are left out here, and come with the tracker's own packet of that tick.
	private static List<SynchedEntityData.DataValue<?>> startData(LivingEntity subject) {
		List<SynchedEntityData.DataValue<?>> values = subject.getEntityData().getNonDefaultValues();
		if (values == null) {
			return List.of();
		}
		if (!subject.isDeadOrDying()) {
			return values;
		}
		List<SynchedEntityData.DataValue<?>> alive = new ArrayList<>(values.size());
		for (SynchedEntityData.DataValue<?> value : values) {
			boolean pose = value.serializer() == EntityDataSerializers.POSE;
			boolean health = value.serializer() == EntityDataSerializers.FLOAT && value.value() instanceof Float amount
					&& amount <= 0.0F && amount == subject.getHealth();
			if (!pose && !health) {
				alive.add(value);
			}
		}
		return alive;
	}

	/** At the tick's end. */
	public void tick() {
		tick++;
		boolean purge = tick % PURGE_TICKS == 0;
		for (Iterator<Int2ObjectMap.Entry<Ring>> iterator = rings.int2ObjectEntrySet().iterator(); iterator.hasNext();) {
			Ring ring = iterator.next().getValue();
			if (ring.open != null) {
				ring.open.removeIf(open -> {
					if (tick - open.nodeTick() > FateClip.TICKS_AFTER) {
						open.clip().close();
						return true;
					}
					return false;
				});
				if (ring.open.isEmpty()) {
					ring.open = null;
				}
			}
			// an entity that is gone, or that stands still, is told about no more
			if (purge && ring.open == null && tick - ring.lastTick > PURGE_TICKS) {
				entries -= ring.frames.size();
				iterator.remove();
			}
		}
	}

	public long bytes() {
		return (long) entries * BYTES_PER_ENTRY + rings.size() * 64L;
	}

	public void clear() {
		for (Ring ring : rings.values()) {
			if (ring.open != null) {
				ring.open.forEach(open -> open.clip().close());
			}
		}
		rings.clear();
		entries = 0;
	}
}
