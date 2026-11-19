package rotp.core.api.fate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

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
 * comes due. A clip names no live entity: {@link #encode} writes it for a phantom id of the sender's.
 */
public final class FateClip {
	public static final int TICKS_BEFORE = 20;
	public static final int TICKS_AFTER = 5;

	public record Pose(double x, double y, double z, float yRot, float xRot, float headYRot, boolean onGround) {}

	/**
	 * @param tick   relative to the node: -20 to 5
	 * @param pose   where the subject was, if it moved or turned in that tick
	 * @param packet another packet about the subject (its synced data, equipment, an animation), still carrying the
	 *               subject's own entity id
	 */
	public record Frame(int tick, @Nullable Pose pose, @Nullable Packet<?> packet) {}

	/** The clip as bytes: each a run of packets in the game protocol's encoding, each with its length before it. */
	public record Encoded(int phantomId, byte[] spawn, List<EncodedFrame> frames) {}

	public record EncodedFrame(int tick, byte[] packets) {}

	private final EntityType<?> entityType;
	private final UUID subject;
	@Nullable private final GameProfile profile;
	private final ResourceKey<Level> dimension;
	private final Pose atNode;
	private final List<SynchedEntityData.DataValue<?>> data;
	private final List<Frame> frames = new ArrayList<>();
	private boolean complete;

	public FateClip(EntityType<?> entityType, UUID subject, @Nullable GameProfile profile, ResourceKey<Level> dimension,
			Pose atNode, List<SynchedEntityData.DataValue<?>> data, List<Frame> before) {
		this.entityType = entityType;
		this.subject = subject;
		this.profile = profile;
		this.dimension = dimension;
		this.atNode = atNode;
		this.data = List.copyOf(data);
		this.frames.addAll(before);
	}

	public EntityType<?> entityType() {
		return entityType;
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

	/** Where the subject stood at the node: the recorded place of the moment. */
	public Pose atNode() {
		return atNode;
	}

	/** The subject's synced data at the node, without the values a new entity has anyway. */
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
	 * The clip for a client: a spawn of the subject's type at its first place with its synced data, then its frames,
	 * every packet about the phantom id and none about the subject's own.
	 */
	public Encoded encode(int phantomId, RegistryAccess registries) {
		return ClipEncoder.encode(this, phantomId, registries);
	}
}
