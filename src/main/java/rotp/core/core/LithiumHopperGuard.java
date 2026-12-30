package rotp.core.core;

import java.util.List;
import java.util.function.Predicate;

/** Both sides of the transfer need the same successful slot insertion. */
final class LithiumHopperGuard {
	private static final String HELPER = "net/caffeinemc/mods/lithium/common/hopper/HopperHelper";
	private static final String STACK = "Lnet/minecraft/world/item/ItemStack;";
	private static final String MOVE = "tryMoveSingleItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/WorldlyContainer;"
			+ STACK + STACK + "ILnet/minecraft/core/Direction;)Z";
	private static final List<HookTarget> HOOKS = List.of(
			HookTarget.of(HELPER, true, MOVE, "Lnet/minecraft/world/Container;setItem(I" + STACK + ")V"),
			HookTarget.of(HELPER, true, MOVE, STACK + "grow(I)V"));

	private final Predicate<String> installed;
	private final HookTarget.ClassBytes classes;
	private Boolean available;

	LithiumHopperGuard(Predicate<String> installed, HookTarget.ClassBytes classes) {
		this.installed = installed;
		this.classes = classes;
	}

	boolean available() {
		if (available == null) available = installed.test("lithium") && HookTarget.check("lithium-hopper-transfer", HOOKS, classes);
		return available;
	}
}
