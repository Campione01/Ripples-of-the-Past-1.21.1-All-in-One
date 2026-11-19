package rotp.core.api.fate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import rotp.core.api.phantom.PhantomMoment;
import rotp.core.subsystems.fate.clip.ClipEncoder;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * The last moments of a subject around a node, as its tracker told them: where it stood and how it looked in the 20
 * ticks before the node and the 5 after. The one who remembers is shown a phantom playing it shortly before the node
 * comes due ({@link #moment}).
 */
public final class FateClip {
	public static final int TICKS_BEFORE = 20;
	public static final int TICKS_AFTER = 5;

	public record Pose(double x, double y, double z, float yRot, float xRot, float headYRot, boolean onGround) {}

	/**
	 * @param tick   relative to the node: -20 to 5
	 * @param pose   where the subject was, if it moved or turned in that tick
	 * @param packet another packet about the subject (its synced data, equipment, an animation, a hurt), carrying the
	 *               entity id it had then
	 */
	public record Frame(int tick, @Nullable Pose pose, @Nullable Packet<?> packet) {}

	private final EntityType<?> entityType;
	private final int entityId;
	private final UUID subject;
	@Nullable private final GameProfile profile;
	private final ResourceKey<Level> dimension;
	private final Pose start;
	private final Pose atNode;
	private final List<SynchedEntityData.DataValue<?>> data;
	private final List<Frame> frames = new ArrayList<>();
	private boolean complete;

	public FateClip(EntityType<?> entityType, int entityId, UUID subject, @Nullable GameProfile profile,
			ResourceKey<Level> dimension, Pose start, Pose atNode, List<SynchedEntityData.DataValue<?>> data, List<Frame> before) {
		this.entityType = entityType;
		this.entityId = entityId;
		this.subject = subject;
		this.profile = profile;
		this.dimension = dimension;
		this.start = start;
		this.atNode = atNode;
		this.data = List.copyOf(data);
		this.frames.addAll(before);
	}

	public EntityType<?> entityType() {
		return entityType;
	}

	/** The subject's entity id when the clip was taken. A rewind gives him another; a phantom keeps this one. */
	public int entityId() {
		return entityId;
	}

	public UUID subject() {
		return subject;
	}

	/** A player's name and skin, so that his phantom can be drawn where he is not. */
	@Nullable
	public GameProfile profile() {
		return profile;
	}

	public ResourceKey<Level> dimension() {
		return dimension;
	}

	/** Where the subject stood when the clip begins. */
	public Pose start() {
		return start;
	}

	/** Where the subject stood at the node: the recorded place of the moment. */
	public Pose atNode() {
		return atNode;
	}

	/** The subject's synced data the phantom starts with, without the values a new entity has anyway. */
	public List<SynchedEntityData.DataValue<?>> data() {
		return data;
	}

	public List<Frame> frames() {
		return Collections.unmodifiableList(frames);
	}

	/** Whether the ticks after the node have passed: a clip is filled on for {@link #TICKS_AFTER} ticks. */
	public boolean complete() {
		return complete;
	}

	/** The recorder adds what the tracker tells after the node. */
	public void add(Frame frame) {
		if (!complete) {
			frames.add(frame);
		}
	}

	public void close() {
		complete = true;
	}

	public int bytes() {
		return 96 + frames.size() * 48 + data.size() * 24;
	}

	/**
	 * The clip as the core's phantom pipeline takes it ({@code rotp.core.api.phantom.PhantomMoments#show}): one entry a
	 * tick from 20 ticks before the node on, the first with the subject's add packet and synced data, the node at
	 * index {@link #TICKS_BEFORE}. Entity ids are the recorded ones.
	 */
	public PhantomMoment moment(RegistryAccess registries) {
		return ClipEncoder.moment(this, registries);
	}
}
