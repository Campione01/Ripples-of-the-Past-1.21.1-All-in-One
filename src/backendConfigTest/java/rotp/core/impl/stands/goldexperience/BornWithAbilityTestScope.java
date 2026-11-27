package rotp.core.impl.stands.goldexperience;

import java.util.Set;

import net.minecraft.server.level.ServerLevel;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

/** Isolates one fixture kind in the overworld's shared birth memory. */
public final class BornWithAbilityTestScope implements AutoCloseable {

	private final Set<String> kinds;
	private final String id;
	private final boolean originallyRemembered;

	@SuppressWarnings("unchecked")
	public BornWithAbilityTestScope(EntitySubtype<?> kind, ServerLevel level) throws ReflectiveOperationException {
		var getData = BornWithAbilityKinds.class.getDeclaredMethod("get", ServerLevel.class);
		getData.setAccessible(true);
		var kindsField = BornWithAbilityKinds.class.getDeclaredField("kinds");
		kindsField.setAccessible(true);
		kinds = (Set<String>) kindsField.get(getData.invoke(null, level));
		id = kind.getId().toString();
		originallyRemembered = kinds.contains(id);
	}

	public void forget() {
		kinds.remove(id);
	}

	@Override
	public void close() {
		if (originallyRemembered) {
			kinds.add(id);
		}
		else {
			forget();
		}
	}
}
