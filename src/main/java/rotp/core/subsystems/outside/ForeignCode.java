package rotp.core.subsystems.outside;

import java.util.Iterator;
import java.util.Set;
import java.util.stream.Stream;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.slots.StandSlotScope;
import rotp.core.subsystems.time.ForeignMotion;

/** Whose code does something: ours is the core and every mod that depends on it, foreign is any other mod's. */
public final class ForeignCode {
	private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
	private static final String MIXIN_EXTRAS = "com.llamalad7.mixinextras.";
	/** The handlers by which the core asks here. */
	private static final String OWN_GUARD = "$jojo_ripples$guard";
	private static final Set<String> ENTRIES = Set.of("hurt", "kill", "setHealth", "die");

	private ForeignCode() {}

	/** @return whether another mod's class; false for ours, the game's, NeoForge's and Java's */
	public static boolean isForeign(Class<?> type) {
		return !isTheGames(type.getName()) && !ForeignMotion.isAware(type);
	}

	/** Whether the code nearest to this call that is a mod's belongs to a foreign one. It walks the stack: for rare things only. */
	static boolean calls() {
		return WALKER.walk(ForeignCode::isForeign);
	}

	static boolean isForeign(Stream<StackWalker.StackFrame> frames) {
		// Whoever wraps a method of the game stands on the stack of each call of it, and so does all that the wrapper goes
		// through before it lets the call go on: none of them has made that call.
		boolean insideAWrapper = false;
		for (Iterator<StackWalker.StackFrame> it = frames.iterator(); it.hasNext();) {
			StackWalker.StackFrame frame = it.next();
			Class<?> type = frame.getDeclaringClass();
			String name = frame.getMethodName();
			if (type.getName().startsWith(MIXIN_EXTRAS) || name.contains("mixinextras$")) {
				insideAWrapper = true;
				continue;
			}
			if (isTheGames(type.getName())) {
				if (name.startsWith("wrapMethod$") || name.startsWith("wrapOperation$") || name.startsWith("redirect$")) {
					insideAWrapper = false;
					continue;
				}
				String mod = insideAWrapper || name.contains(OWN_GUARD) ? null : ForeignMotion.handlerMod(name);
				if (mod != null) {
					return !ForeignMotion.awareMod(mod);
				}
			}
			else if (!insideAWrapper && type.getPackage() != ForeignCode.class.getPackage() && !isEntryOf(type, name)) {
				return !ForeignMotion.isAware(type);
			}
		}
		return false;
	}

	/** A body of a mod that is being hurt or killed is called and does not call. A Stand hands it on to itself and its user. */
	private static boolean isEntryOf(Class<?> type, String name) {
		return LivingEntity.class.isAssignableFrom(type) && ENTRIES.contains(name)
				|| type == StandEntity.class || type == StandSlotScope.class;
	}

	private static boolean isTheGames(String type) {
		return type.startsWith("net.minecraft.") || type.startsWith("com.mojang.") || type.startsWith("net.neoforged.")
				|| type.startsWith("java.") || type.startsWith("jdk.") || type.startsWith("sun.")
				|| type.startsWith("org.spongepowered.") || type.startsWith(MIXIN_EXTRAS);
	}
}
