package rotp.core.api.overwrite;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Native capabilities for one operation, independent of current prices and data-pack tuning.
 * Keys of modes are stable option names. The empty string denotes the optionless mode.
 */
public record OperationSchema(ResourceLocation operationId, int receiptVersion, Kind kind, Map<String, Mode> modes) {
	public enum Kind { EVENT, STATE }
	public enum Intent { BENEFICIAL, HOSTILE, NEUTRAL }
	public enum InputKind { NUMBER, TEXT, FLAG, CHOICE, REGISTRY_ID, SUBJECT }
	/** Only a self operation requiring unavailable native state can use an explicitly consenting ally. */
	public enum SelfAccess { DIRECT, NATIVE_OR_CONSENTING_ALLY }

	public OperationSchema {
		Objects.requireNonNull(operationId);
		Objects.requireNonNull(kind);
		if (receiptVersion < 1) throw new IllegalArgumentException("Invalid receipt version");
		modes = Map.copyOf(modes);
		if (modes.isEmpty()) throw new IllegalArgumentException("Missing operation modes");
	}

	public static OperationSchema simple(ResourceLocation id, Kind kind, SubjectRef.Kind target, Intent intent) {
		return new OperationSchema(id, 1, kind, Map.of("", new Mode(Set.of(target), intent,
				SelfAccess.DIRECT, Optional.empty(), Set.of(), Map.of())));
	}

	/** Structural validation only. The host and provider still check the live target and permissions. */
	public boolean accepts(SubjectRef.Kind target, WriteRequest.Parameters parameters) {
		Mode mode = modes.get(parameters.option());
		return mode != null && mode.targets().contains(target) && mode.accepts(parameters);
	}

	/** A provider may further restrict a particular mode or dynamic choice in its plan. */
	public record Mode(Set<SubjectRef.Kind> targets, Intent intent, SelfAccess selfAccess,
			Optional<Magnitude> magnitude, Set<String> shapes, Map<String, Field> inputs) {
		public Mode {
			targets = Set.copyOf(targets);
			if (targets.isEmpty()) throw new IllegalArgumentException("Missing target kinds");
			Objects.requireNonNull(intent);
			Objects.requireNonNull(selfAccess);
			Objects.requireNonNull(magnitude);
			shapes = Set.copyOf(shapes);
			inputs = Map.copyOf(inputs);
		}

		public boolean accepts(WriteRequest.Parameters parameters) {
			if (magnitude.isPresent() ? !magnitude.get().accepts(parameters.magnitude())
					: parameters.magnitude() != 0) return false;
			if (!parameters.shape().isEmpty() && !shapes.contains(parameters.shape())) return false;
			if (!inputs.keySet().containsAll(parameters.inputs().keySet())) return false;
			for (var entry : inputs.entrySet()) {
				var input = parameters.inputs().get(entry.getKey());
				var field = entry.getValue();
				if (input == null ? field.required() : !field.accepts(input)) return false;
			}
			return true;
		}
	}

	/** Stepped values may be signed. The unit is a localization key, never a rendered label. */
	public record Magnitude(double min, double max, double step, String unit) {
		public Magnitude {
			Objects.requireNonNull(unit);
			if (!Double.isFinite(min) || !Double.isFinite(max) || !Double.isFinite(step)
					|| max < min || step <= 0) throw new IllegalArgumentException("Invalid magnitude range");
		}

		public boolean accepts(double value) {
			if (!Double.isFinite(value) || value < min || value > max) return false;
			double steps = (value - min) / step;
			return Math.abs(steps - Math.rint(steps)) <= 1.0E-9;
		}
	}

	/** An empty choice set allows the provider to supply authorized choices for this request. */
	public record Field(InputKind kind, boolean required, Optional<Magnitude> range, Set<String> choices) {
		public Field {
			Objects.requireNonNull(kind);
			Objects.requireNonNull(range);
			choices = Set.copyOf(choices);
			if (range.isPresent() && kind != InputKind.NUMBER || !choices.isEmpty() && kind != InputKind.CHOICE) {
				throw new IllegalArgumentException("Field constraints do not match " + kind);
			}
		}

		public boolean accepts(WriteRequest.Input input) {
			if (kind != input.kind()) return false;
			if (input instanceof WriteRequest.Amount amount && range.isPresent()) return range.get().accepts(amount.value());
			return !(input instanceof WriteRequest.Selection selection)
					|| choices.isEmpty() || choices.contains(selection.key());
		}
	}

	/** A translation and its public display arguments. Create a fresh component for each recipient. */
	public record Label(String key, List<String> arguments) {
		public Label {
			Objects.requireNonNull(key);
			arguments = List.copyOf(arguments);
		}

		public Component component() {
			return Component.translatable(key, arguments.toArray());
		}
	}
}
