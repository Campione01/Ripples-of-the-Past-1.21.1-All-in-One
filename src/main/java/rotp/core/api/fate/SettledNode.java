package rotp.core.api.fate;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * One node of a set an add-on settles itself ({@link FateLedger#settled}): a result that was decided and not dealt.
 *
 * @param subject  whom it will befall; null for a scene node, which needs a {@link SceneHandler}
 * @param kind     one of {@link FateKinds}, or a kind the add-on registered
 * @param offset   ticks after the landing of the rewind the set is carried through
 * @param payload  the result, in the kind's own form
 * @param cause    what brings it about
 * @param takeClip whether the subject's last 20 ticks up to now are kept with the node, for the phantom of the one
 *                 who remembers; for a subject who is in memory now
 */
public record SettledNode(@Nullable UUID subject, ResourceLocation kind, int offset, CompoundTag payload,
		@Nullable FateCause cause, boolean takeClip) {

	public SettledNode {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(payload, "payload");
	}

	/** A death that will come due at the offset. */
	public static SettledNode death(UUID subject, int offset, @Nullable FateCause cause, boolean takeClip) {
		return new SettledNode(Objects.requireNonNull(subject, "subject"), FateKinds.DEATH, offset, new CompoundTag(), cause,
				takeClip);
	}

	/** An injury that leaves the subject at this health, if he has more by then. */
	public static SettledNode injury(UUID subject, int offset, float healthAfter, float maxHealth, @Nullable FateCause cause,
			boolean takeClip) {
		CompoundTag payload = new CompoundTag();
		payload.putFloat("HealthAfter", healthAfter);
		payload.putFloat("MaxHealth", maxHealth);
		return new SettledNode(Objects.requireNonNull(subject, "subject"), FateKinds.INJURY, offset, payload, cause, takeClip);
	}

	/** A node with no subject, of a kind that has a {@link SceneHandler}. */
	public static SettledNode scene(ResourceLocation kind, int offset, CompoundTag payload, @Nullable FateCause cause) {
		return new SettledNode(null, kind, offset, payload, cause, false);
	}
}
