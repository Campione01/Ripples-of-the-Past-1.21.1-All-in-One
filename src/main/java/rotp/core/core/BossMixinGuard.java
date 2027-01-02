package rotp.core.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.objectweb.asm.Opcodes;

/**
 * A branch holds the mixins that need each other: one of them alone could leave a boss with half of its own rules. A changed
 * mod loses only the branch it changed, after a single warning. Without the mod all of its mixins are left out silently.
 * Other mixins of {@code modcompat} have a branch here as well.
 */
final class BossMixinGuard {
	private record Branch(String name, String modId, Set<String> mixins, List<HookTarget> hooks) {
		/** A mixin can have several branches, one for each of its classes. */
		boolean holds(String target, String mixin) {
			return mixins.contains(mixin) && hooks.stream().anyMatch(hook -> hook.owner().equals(target.replace('.', '/')));
		}
	}

	private static final String DAMAGE_SOURCE = "net/minecraft/world/damagesource/DamageSource";
	private static final String HURT = "(L" + DAMAGE_SOURCE + ";F)Z";
	private static final String ENTITY = "()Lnet/minecraft/world/entity/Entity;";
	private static final String DAMAGE_PRE = "(Lnet/neoforged/neoforge/event/entity/living/LivingDamageEvent$Pre;)V";

	private static final String CAVES = "com/github/alexmodguy/alexscaves/server/entity/";
	private static final String CONFLUENCE = "org/confluence/mod/common/entity/boss/";
	private static final String YOUKAI = "dev/xkmc/youkaishomecoming/content/entity/";
	private static final String YOUKAI_BODY = YOUKAI + "foundation/DamageClampEntity";
	private static final String RUMIA = YOUKAI + "characters/rumia/RumiaEntity";
	private static final String ELDRITCH_EVENTS = "net/acetheeldritchking/discerning_the_eldritch/events/ServerEvents";
	private static final String SHIP = "server/ghostship/ShipEntity";
	private static final String ANCHOR = "server/ghostship/AnchorEntity";
	private static final String WINEFOX_PACKAGE = "com/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/";
	private static final String WINEFOX = WINEFOX_PACKAGE + "MagicalWinefoxBossEntity";
	private static final String WINEFOX_HEALTH = WINEFOX_PACKAGE + "WinefoxBossHealthController";
	private static final String SUN_SPIRIT = "com/aetherteam/aether/entity/monster/dungeon/boss/SunSpirit";

	private static final List<Branch> BRANCHES = List.of(
			limb("caves-limb", "util/ACMultipartEntity"),
			limb("hullbreaker", "living/HullbreakerPartEntity"),
			limb("magnetron", "living/MagnetronPartEntity"),
			limb("sauropod", "living/SauropodPartEntity"),
			limb("tremorzilla", "living/TremorzillaPartEntity"),
			new Branch("limit-break-confluence-target", "confluence", Set.of("modcompat.ConfluenceBossMixin"), List.of(
					HookTarget.method(CONFLUENCE + "BaseBoss", "canAttack", "(Lnet/minecraft/world/entity/LivingEntity;)Z", false))),
			new Branch("limit-break-cultist-clone", "confluence", Set.of("modcompat.ConfluenceCultistCloneMixin"), List.of(
					HookTarget.method(CONFLUENCE + "LunaticCultistClone", "hurt", HURT, false))),
			new Branch("limit-break-hill-of-flesh", "confluence", Set.of("modcompat.ConfluenceHillOfFleshMixin"), List.of(
					HookTarget.method(CONFLUENCE + "HillOfFlesh", "hurt", HURT, false))),
			new Branch("limit-break-youkai-attacker", "youkaishomecoming", Set.of("modcompat.YoukaiStandHitMixin"), List.of(
					HookTarget.method(YOUKAI_BODY, "hurt", HURT, false))),
			new Branch("limit-break-youkai-cooldown", "youkaishomecoming", Set.of("modcompat.YoukaiCooldownMixin"), List.of(
					HookTarget.call(YOUKAI_BODY, "hurt", HURT, false,
							Opcodes.INVOKEVIRTUAL, YOUKAI + "youkai/YoukaiFeatureSet", "damageCoolDown", "()Z"))),
			new Branch("limit-break-youkai-clamp", "youkaishomecoming", Set.of("modcompat.YoukaiDamageClampMixin"), List.of(
					HookTarget.call(YOUKAI_BODY, "hurtFinal", "(L" + DAMAGE_SOURCE + ";F)V", false,
							Opcodes.INVOKEVIRTUAL, YOUKAI_BODY, "clampDamage", "(L" + DAMAGE_SOURCE + ";F)F"))),
			new Branch("limit-break-rumia", "youkaishomecoming", Set.of("modcompat.YoukaiRumiaMixin"), List.of(
					HookTarget.call(RUMIA, "hurt", HURT, false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "is", "(Lnet/minecraft/tags/TagKey;)Z"))),
			new Branch("limit-break-ascended-one", "discerning_the_eldritch", Set.of("modcompat.AscendedOneCapMixin"), List.of(
					HookTarget.call(ELDRITCH_EVENTS, "livingDamageEventPre", DAMAGE_PRE, true,
							Opcodes.INVOKESTATIC, "net/acetheeldritchking/aces_spell_utils/utils/ASUtils", "basicDamageCap", "(FFF)F"))),
			new Branch("limit-break-ghost-ship", "ghost_ship", Set.of("modcompat.GhostShipCutMixin"), List.of(
					HookTarget.call("server/ghostship/GhostShipMod", HookTarget.ANY_NAME, DAMAGE_PRE, true,
							Opcodes.INVOKEVIRTUAL, SHIP, "receivingAnchorDamage", "()Z"))),
			new Branch("limit-break-ghost-ship-anchor", "ghost_ship", Set.of("modcompat.GhostShipAnchorMixin"), List.of(
					HookTarget.call(ANCHOR, "hurt", HURT, false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "getEntity", ENTITY),
					HookTarget.call(SHIP, "hurtThroughAnchor", "(L" + ANCHOR + ";L" + DAMAGE_SOURCE + ";F)Z", false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "getEntity", ENTITY))),
			new Branch("limit-break-winefox", "touhou_little_maid_spell",
					Set.of("modcompat.WinefoxBossMixin", "modcompat.WinefoxHealthMixin"), List.of(
					HookTarget.method(WINEFOX, "isPhaseTwo", "()Z", false),
					HookTarget.method(WINEFOX, "isTransitioning", "()Z", false),
					HookTarget.call(WINEFOX, "hurtGuarded", HURT, false,
							Opcodes.INVOKESTATIC, WINEFOX_HEALTH, "wouldBlockHitInterval", "(L" + WINEFOX + ";)Z"),
					HookTarget.call(WINEFOX_HEALTH, "write", "(L" + WINEFOX + ";F)V", true,
							Opcodes.INVOKESTATIC, WINEFOX_HEALTH, "isWithinHitInterval", "(L" + WINEFOX + ";)Z"),
					HookTarget.call(WINEFOX_HEALTH, "write", "(L" + WINEFOX + ";F)V", true,
							Opcodes.INVOKESTATIC, WINEFOX_HEALTH, "restore", "(L" + WINEFOX + ";FFL" + WINEFOX_HEALTH + "$Cause;)V"))),
			new Branch("limit-break-winefox-attacker", "touhou_little_maid_spell", Set.of("modcompat.WinefoxStandMixin"), List.of(
					HookTarget.method(WINEFOX, "mobAttacker", "(L" + DAMAGE_SOURCE + ";)Lnet/minecraft/world/entity/LivingEntity;", true),
					HookTarget.call(WINEFOX, "isChallengerPlayerDamage", "(L" + DAMAGE_SOURCE + ";)Z", false,
							Opcodes.INVOKEVIRTUAL, DAMAGE_SOURCE, "getEntity", ENTITY))),
			new Branch("winefox-resend", "touhou_little_maid_spell", Set.of("modcompat.WinefoxResendMixin"), List.of(
					HookTarget.method(WINEFOX, "maidspell$onBlockedRemoval", "(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", false))),
			new Branch("limit-break-sun-spirit", "aether", Set.of("modcompat.SunSpiritMixin"), List.of(
					HookTarget.method(SUN_SPIRIT, "isBossFight", "()Z", false))),
			new Branch("turned-villager-stand", "mca", Set.of("modcompat.VillagerLikeTurningMixin"), List.of(
					HookTarget.method("net/conczin/mca/entity/VillagerLike", "convertPreservingUuid", "(Lnet/minecraft/world/entity/Mob;"
							+ "Lnet/minecraft/world/entity/EntityType;ZLjava/util/function/ToDoubleFunction;)Lnet/minecraft/world/entity/Mob;", true))));

	private final Predicate<String> installed;
	private final HookTarget.ClassBytes classes;
	private final Map<String, Boolean> available = new HashMap<>();

	private static Branch limb(String name, String type) {
		return new Branch("limit-break-" + name, "alexscaves", Set.of("modcompat.AlexCavesPartMixin"),
				List.of(HookTarget.method(CAVES + type, "hurt", HURT, false)));
	}

	BossMixinGuard(Predicate<String> installed, HookTarget.ClassBytes classes) {
		this.installed = installed;
		this.classes = classes;
	}

	boolean shouldApply(String target, String mixin) {
		for (Branch branch : BRANCHES) {
			if (branch.holds(target, mixin)) return check(branch);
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
