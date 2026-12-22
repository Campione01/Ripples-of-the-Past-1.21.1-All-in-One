package rotp.core.core;

import java.io.IOException;
import java.util.List;

import org.objectweb.asm.Opcodes;

/**
 * The two mixins on the Winefox boss belong together: one of them alone would leave her with half of her own rules.
 * Without her mod both are left out silently, with a changed one after a single warning.
 */
final class WinefoxMixinGuard {
	private static final String PACKAGE = "com/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/";
	private static final String BOSS = PACKAGE + "MagicalWinefoxBossEntity";
	private static final String HEALTH = PACKAGE + "WinefoxBossHealthController";
	private static final String OF_BOSS = "(L" + BOSS + ";";

	private static final List<HookTarget> HOOKS = List.of(
			HookTarget.method(BOSS, "isPhaseTwo", "()Z", false),
			HookTarget.method(BOSS, "isTransitioning", "()Z", false),
			HookTarget.call(BOSS, "hurtGuarded", "(Lnet/minecraft/world/damagesource/DamageSource;F)Z", false,
					Opcodes.INVOKESTATIC, HEALTH, "wouldBlockHitInterval", OF_BOSS + ")Z"),
			HookTarget.call(HEALTH, "write", OF_BOSS + "F)V", true,
					Opcodes.INVOKESTATIC, HEALTH, "isWithinHitInterval", OF_BOSS + ")Z"),
			HookTarget.call(HEALTH, "write", OF_BOSS + "F)V", true,
					Opcodes.INVOKESTATIC, HEALTH, "restore", OF_BOSS + "FFL" + HEALTH + "$Cause;)V"));

	private final HookTarget.ClassBytes classes;
	private Boolean available;

	WinefoxMixinGuard(HookTarget.ClassBytes classes) {
		this.classes = classes;
	}

	boolean shouldApply(String mixinName) {
		return switch (mixinName) {
			case "modcompat.WinefoxBossMixin", "modcompat.WinefoxHealthMixin" -> check();
			default -> true;
		};
	}

	private synchronized boolean check() {
		if (available == null) available = installed() && HookTarget.check("limit-break-winefox", HOOKS, classes);
		return available;
	}

	private boolean installed() {
		try {
			classes.read(BOSS.replace('/', '.'));
			return true;
		}
		catch (ClassNotFoundException absent) {
			return false;
		}
		catch (IOException | RuntimeException | LinkageError unreadable) {
			return true;
		}
	}
}
