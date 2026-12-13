package rotp.core.api.overwrite;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

import net.minecraft.server.level.ServerPlayer;

/**
 * Server-side implementation of operations owned by one module. Only the immutable schemas
 * may be consulted off the server thread. Do not retain request or context references.
 */
public interface OverwriteProvider {
	/** Describes all operations supported by this handler without consulting a level. */
	Collection<OperationSchema> schema();

	/** Pure, repeatable preview. Revalidate referenced generations before applying the selected plan. */
	WritePlan plan(WriteRequest request);

	/** Commit the whole group or undo its partial changes before returning a refusal. */
	ApplyResult apply(ApplyContext context, WritePlan.Ready plan);

	sealed interface ApplyResult permits Receipt, Refusal {}

	/** Revert only the state owned by this record. Repeated cleanup must be safe. */
	RestoreOutcome restore(RestoreContext context, Receipt receipt);

	/** Dynamic choices visible to this writer, keyed independently of the displayed label. */
	default List<Choice> choices(WriteRequest request, String field) {
		return List.of();
	}

	record Choice(String key, OperationSchema.Label label) {
		public Choice {
			Objects.requireNonNull(key);
			Objects.requireNonNull(label);
		}
	}

	/** Reconnect a saved effect without replaying the original action, cost or reward. */
	default RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
		return RestoreOutcome.ACTIVE;
	}

	/** Send native state to this authorized viewer after commit, restore or tracking start. */
	default void sync(RestoreContext context, Receipt receipt, ServerPlayer viewer) {}
}
