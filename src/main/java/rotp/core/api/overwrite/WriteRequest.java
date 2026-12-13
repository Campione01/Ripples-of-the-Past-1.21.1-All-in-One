package rotp.core.api.overwrite;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import rotp.core.api.overwrite.OperationSchema.InputKind;

/**
 * Server-resolved input to planning. Level and writer are borrowed for this call only.
 * The host rechecks permission, contact and any operation-specific consent at commit.
 */
public record WriteRequest(ServerLevel level, ServerPlayer writer, long gameTime,
		ResourceLocation operationId, ResourceLocation handlerId, SubjectRef target,
		Route route, Parameters parameters, TierView tier, Evidence evidence) {
	public WriteRequest {
		Objects.requireNonNull(level);
		Objects.requireNonNull(writer);
		Objects.requireNonNull(operationId);
		Objects.requireNonNull(handlerId);
		Objects.requireNonNull(target);
		Objects.requireNonNull(route);
		Objects.requireNonNull(parameters);
		Objects.requireNonNull(tier);
		Objects.requireNonNull(evidence);
	}

	public MinecraftServer server() { return level.getServer(); }

	public enum Route { SELF, MARK, CONTACT, CROSSHAIR, HAND, STAND, DOMAIN, WORLD }

	public record Evidence(Optional<UUID> mark, Optional<Vec3> contact, Optional<UUID> realmSession,
			Optional<Consent> consent) {
		public static final Evidence NONE = new Evidence(Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.empty());

		public Evidence {
			Objects.requireNonNull(mark);
			Objects.requireNonNull(contact);
			Objects.requireNonNull(realmSession);
			Objects.requireNonNull(consent);
		}
	}

	/** Identifies one acceptance by one beneficiary for one writer and one operation. */
	public record Consent(UUID acceptanceId, UUID beneficiaryId, UUID writerId, ResourceLocation operationId) {
		public Consent {
			Objects.requireNonNull(acceptanceId);
			Objects.requireNonNull(beneficiaryId);
			Objects.requireNonNull(writerId);
			Objects.requireNonNull(operationId);
		}
	}

	public record Parameters(double magnitude, String option, String shape, boolean permanent, Map<String, Input> inputs) {
		public Parameters {
			if (!Double.isFinite(magnitude)) throw new IllegalArgumentException("Non-finite magnitude");
			Objects.requireNonNull(option);
			Objects.requireNonNull(shape);
			inputs = Map.copyOf(inputs);
		}
	}

	public sealed interface Input {
		InputKind kind();
	}

	public record Amount(double value) implements Input {
		public Amount {
			if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite amount");
		}
		@Override public InputKind kind() { return InputKind.NUMBER; }
	}

	/** Keeps formatting significant to the owner, including leading zeroes. */
	public record Text(String value) implements Input {
		public Text { Objects.requireNonNull(value); }
		@Override public InputKind kind() { return InputKind.TEXT; }
	}

	public record Flag(boolean value) implements Input {
		@Override public InputKind kind() { return InputKind.FLAG; }
	}

	public record Selection(String key) implements Input {
		public Selection { Objects.requireNonNull(key); }
		@Override public InputKind kind() { return InputKind.CHOICE; }
	}

	public record RegistryId(ResourceLocation id) implements Input {
		public RegistryId { Objects.requireNonNull(id); }
		@Override public InputKind kind() { return InputKind.REGISTRY_ID; }
	}

	/** A related entity, slot or point resolved by the host. */
	public record Related(SubjectRef subject) implements Input {
		public Related { Objects.requireNonNull(subject); }
		@Override public InputKind kind() { return InputKind.SUBJECT; }
	}
}
