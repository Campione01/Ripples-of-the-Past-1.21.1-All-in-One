package rotp.core.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.objectweb.asm.Opcodes;

/**
 * The mixins on the bosses of one mod belong together: one of them alone could leave a boss with half of its own rules.
 * Without the mod they are left out silently, with a changed one after a single warning.
 */
final class BossMixinGuard {
	record Branch(String name, String modId, Set<String> mixins, List<HookTarget> hooks) {}

	private static final String DAMAGE_SOURCE = "net/minecraft/world/damagesource/DamageSource";
	private static final String HURT = "(L" + DAMAGE_SOURCE + ";F)Z";
	private static final String ENTITY = "()Lnet/minecraft/world/entity/Entity;";
	private static final String DAMAGE_PRE = "(Lnet/neoforged/neoforge/event/entity/living/LivingDamageEvent$Pre;)V";

	private static final String RUMIA = "dev/xkmc/youkaishomecoming/content/entity/characters/rumia/RumiaEntity";
	private static final String ELDRITCH_EVENTS = "net/acetheeldritchking/discerning_the_eldritch/events/ServerEvents";
	private static final String SHIP = "server/ghostship/ShipEntity";
	private static final String ANCHOR = "server/ghostship/AnchorEntity";
	private static final String WINEFOX_PACKAGE = "com/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/";
	private static final String WINEFOX = WINEFOX_PACKAGE + "MagicalWinefoxBossEntity";
	private static final String WINEFOX_HEALTH = WINEFOX_PACKAGE + "WinefoxBossHealthController";

	static final List<Branch> BRANCHES = List.of(
			new Branch("limit-break-rumia", "youkaishomecoming", Set.of("modcompat.YoukaiRumiaMixin"), List.of(
					HookTarget.call(RUMIA, "hurt", HURT, false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "is", "(Lnet/minecraft/tags/TagKey;)Z"))),
			new Branch("limit-break-ascended-one", "discerning_the_eldritch", Set.of("modcompat.AscendedOneCapMixin"), List.of(
					HookTarget.call(ELDRITCH_EVENTS, "livingDamageEventPre", DAMAGE_PRE, true,
							Opcodes.INVOKESTATIC, "net/acetheeldritchking/aces_spell_utils/utils/ASUtils", "basicDamageCap", "(FFF)F"))),
			new Branch("limit-break-ghost-ship", "ghost_ship", Set.of("modcompat.GhostShipCutMixin", "modcompat.GhostShipAnchorMixin"), List.of(
					HookTarget.call("server/ghostship/GhostShipMod", HookTarget.ANY_NAME, DAMAGE_PRE, true,
							Opcodes.INVOKEVIRTUAL, SHIP, "receivingAnchorDamage", "()Z"),
					HookTarget.call(ANCHOR, "hurt", HURT, false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "getEntity", ENTITY),
					HookTarget.call(SHIP, "hurtThroughAnchor", "(L" + ANCHOR + ";L" + DAMAGE_SOURCE + ";F)Z", false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "getEntity", ENTITY))),
			new Branch("limit-break-winefox", "touhou_little_maid_spell",
					Set.of("modcompat.WinefoxBossMixin", "modcompat.WinefoxHealthMixin", "modcompat.WinefoxStandMixin"), List.of(
					HookTarget.method(WINEFOX, "isPhaseTwo", "()Z", false),
					HookTarget.method(WINEFOX, "isTransitioning", "()Z", false),
					HookTarget.call(WINEFOX, "hurtGuarded", HURT, false,
							Opcodes.INVOKESTATIC, WINEFOX_HEALTH, "wouldBlockHitInterval", "(L" + WINEFOX + ";)Z"),
					HookTarget.call(WINEFOX_HEALTH, "write", "(L" + WINEFOX + ";F)V", true,
							Opcodes.INVOKESTATIC, WINEFOX_HEALTH, "isWithinHitInterval", "(L" + WINEFOX + ";)Z"),
					HookTarget.call(WINEFOX_HEALTH, "write", "(L" + WINEFOX + ";F)V", true,
							Opcodes.INVOKESTATIC, WINEFOX_HEALTH, "restore", "(L" + WINEFOX + ";FFL" + WINEFOX_HEALTH + "$Cause;)V"),
					HookTarget.method(WINEFOX, "mobAttacker", "(L" + DAMAGE_SOURCE + ";)Lnet/minecraft/world/entity/LivingEntity;", true),
					HookTarget.call(WINEFOX, "isChallengerPlayerDamage", "(L" + DAMAGE_SOURCE + ";)Z", false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "getEntity", ENTITY))));

	private final Predicate<String> installed;
	private final HookTarget.ClassBytes classes;
	private final Map<String, Boolean> available = new HashMap<>();

	BossMixinGuard(Predicate<String> installed, HookTarget.ClassBytes classes) {
		this.installed = installed;
		this.classes = classes;
	}

	boolean shouldApply(String mixinName) {
		for (Branch branch : BRANCHES) {
			if (branch.mixins.contains(mixinName)) return check(branch);
		}
		return true;
	}

	private synchronized boolean check(Branch branch) {
		Boolean known = available.get(branch.name);
		if (known == null) {
			known = installed.test(branch.modId) && HookTarget.check(branch.name, branch.hooks, classes);
			available.put(branch.name, known);
		}
		return known;
	}
}
