package rotp.core.client.entityanim;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandBlow;
import rotp.core.api.stand.StandWeaponHand;
import rotp.core.api.stand.StandWeaponProfile;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.client.standskin.StandSkin;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility.StandEntityChargedHeavy;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandWeaponHands;
import rotp.core.util.functions.UtilFunctions;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;

/**
 * The clips of a Stand that holds a weapon with a {@link StandWeaponProfile}: the weapon's variant of a clip, and the arm the
 * Stand's usual clip strikes with where it has no variant. The names and their order are in the profile's documentation.
 */
final class StandWeaponClips {
	private static final String LEFT_SIDE = "_left";
	private static final String RIGHT_SIDE = "_right";

	private final StandWeaponProfile profile;
	private final HumanoidArm weaponArm;
	private final Look look;
	private final List<AnimationSet> skinSets;
	// those with any clip of the variant, in the order they are asked
	private final List<AnimationSet> variantSets = new ArrayList<>(2);
	private final List<String> prefixes = new ArrayList<>(3);

	/** What the Stand shows of itself; the rapier and the armor are Silver Chariot's, both on for any other Stand. */
	record Look(boolean silverChariot, boolean rapierOut, boolean armorOn, boolean armsOnly) {}

	StandWeaponClips(StandWeaponProfile profile, HumanoidArm weaponArm, Look look,
			List<AnimationSet> skinSets, List<AnimationSet> weaponSets) {
		this.profile = profile;
		this.weaponArm = weaponArm;
		this.look = look;
		this.skinSets = skinSets;
		profile.clipVariant().ifPresent(variant -> {
			for (List<AnimationSet> sets : List.of(skinSets, weaponSets)) {
				sets.stream().filter(set -> set.hasVariant(variant)).forEach(variantSets::add);
			}
			if (!look.rapierOut) prefixes.add(variant + "_" + AnimationSet.RAPIERLESS_PREFIX);
			if (!look.armorOn) prefixes.add(variant + "_" + AnimationSet.ARMORLESS_PREFIX);
			prefixes.add(variant + "_");
		});
	}

	/** Null when the Stand holds no such weapon. */
	@Nullable
	static StandWeaponClips of(StandEntity stand, @Nullable StandSkin skin) {
		StandWeaponProfiles.Held weapon = skin != null ? StandWeaponProfiles.held(stand) : null;
		if (weapon == null) {
			return null;
		}
		List<AnimationSet> skinSets = new ArrayList<>(2);
		skin.getStandAnimation(set -> {
			skinSets.add(set);
			return null;
		});
		List<AnimationSet> weaponSets = new ArrayList<>(2);
		AnimationLoader loader = AnimationLoader.getInstance();
		if (loader != null && weapon.profile().animations().isPresent()) {
			ResourceLocation all = weapon.profile().animations().get();
			ResourceLocation standType = stand.getStandType();
			if (standType != null) {
				addSet(weaponSets, loader.getAnimSet(all.withSuffix("/" + standType.getNamespace() + "/" + standType.getPath())));
			}
			addSet(weaponSets, loader.getAnimSet(all));
		}
		return new StandWeaponClips(weapon.profile(), UtilFunctions.getHandSide(stand, weapon.hand()),
				new Look(StandWeaponHands.isSilverChariot(stand), stand.isSilverChariotRapierVisible(),
						stand.isSilverChariotArmorVisible(), stand.isArmsOnlyMode()),
				skinSets, weaponSets);
	}

	private static void addSet(List<AnimationSet> sets, @Nullable AnimationSet set) {
		if (set != null) {
			sets.add(set);
		}
	}

	/**
	 * The weapon's clip for this request, as it is written, null when the usual one plays. Of the names the request may go by
	 * (its own, its aliases, the ported ones) the first one with a clip decides, the weapon's or the Stand's own: a move the
	 * Stand has a clip for is not drawn as the weapon's blow because an alias of its name is one.
	 *
	 * @param portedName finds the first of the action's other names that passes the test (AnimationSet.portedActionClipName)
	 */
	@Nullable
	RotpAnimDefinition variant(ActionAnimIdentifier request, @Nullable HumanoidArm strikingArm,
			Function<Predicate<String>, String> portedName) {
		if (variantSets.isEmpty()) {
			return null;
		}
		RotpAnimDefinition[] found = { null };
		Predicate<String> decides = name -> {
			found[0] = variant(name, request.index(), strikingArm);
			return found[0] != null || skinSets.stream().anyMatch(set -> set.hasClip(name));
		};
		Predicate<String> decidesByAnyAlias = name -> decides.test(name) || AnimationSet.aliasedKey(name, decides) != null;
		String name = withoutLook(withoutSide(request.name()));
		if (AnimationSet.prefersGenericClipToAliases(name)) {
			decides.test(name);
		}
		else if (!decidesByAnyAlias.test(name)) {
			portedName.apply(decidesByAnyAlias);
		}
		return found[0];
	}

	@Nullable
	private RotpAnimDefinition variant(String clip, int index, @Nullable HumanoidArm strikingArm) {
		// the clips are made for a weapon in the right hand: one in the left hand plays the other side's, mirrored
		boolean mirrored = weaponArm == HumanoidArm.LEFT;
		for (AnimationSet set : variantSets) {
			for (String prefix : prefixes) {
				String name = prefix + clip;
				RotpAnimDefinition found = null;
				if (strikingArm != null) {
					boolean rightSide = (strikingArm == HumanoidArm.RIGHT) != mirrored;
					found = set.getExactAnim(name + (rightSide ? RIGHT_SIDE : LEFT_SIDE), index, look.armsOnly);
				}
				if (found == null) {
					found = set.getExactAnim(name, index, look.armsOnly);
				}
				if (found == null && strikingArm == null) {
					String side = AnimationSet.mirroredBaseFallback(name, key -> set.getExactAnim(key, index, look.armsOnly) != null);
					found = side != null ? set.getExactAnim(side, index, look.armsOnly) : null;
				}
				if (found != null) {
					return mirrored ? found.mirrored() : found;
				}
			}
		}
		return null;
	}

	/** The arm the Stand's usual clip of this action has to strike with, null to play it as it is. */
	@Nullable
	HumanoidArm armOfUsualClip(@Nullable EntityActionInstance action, @Nullable HumanoidArm strikingArm) {
		StandBlow blow = action instanceof StandEntityPunch ? StandBlow.LIGHT
				: action instanceof StandEntityHeavyPunch || action instanceof StandEntityChargedHeavy ? StandBlow.HEAVY : null;
		boolean asUsual = !look.silverChariot && blow != null && profile.blow(blow).hand() == StandWeaponHand.USUAL;
		return asUsual ? null : strikingArm;
	}

	/** Whether Silver Chariot fights with the weapon and its rapier; its own clips then play as {@link #usual} takes them apart. */
	boolean twoBlades() {
		return look.silverChariot && look.rapierOut;
	}

	/**
	 * The Stand's usual clip as it plays with the weapon. All of Silver Chariot's were made for the rapier in its right hand, and
	 * its other arm moves where a second blade would go through the body. So with two blades both arms do what the right one
	 * does, and in a blow of one arm the other keeps the stance.
	 *
	 * @param arm the only one that strikes, null for a pose or a blow of both
	 * @param stance the clip the Stand stands with, or null from it when there is none
	 */
	RotpAnimDefinition usual(RotpAnimDefinition clip, @Nullable HumanoidArm arm, Supplier<RotpAnimDefinition> stance) {
		if (!look.silverChariot) {
			return arm != null && clip.strikingArm() == arm.getOpposite() ? clip.mirrored() : clip;
		}
		if (twoBlades() && arm == null) {
			return clip.withArmOf(HumanoidArm.LEFT, clip.mirrored()).withSecondSword(weaponArm);
		}
		RotpAnimDefinition striking = (arm == HumanoidArm.LEFT ? clip.mirrored() : clip).withSecondSword(weaponArm);
		return twoBlades() ? resting(striking, arm.getOpposite(), stance) : striking;
	}

	/**
	 * As {@link #usual} for a barrage, whose clip strokes with one arm or with both, and may have to do it the other way.
	 *
	 * @param inTurn both have to strike
	 */
	RotpAnimDefinition usualBarrage(RotpAnimDefinition clip, @Nullable HumanoidArm arm, boolean inTurn, Supplier<RotpAnimDefinition> stance) {
		HumanoidArm madeFor = clip.strikingArm();
		if (inTurn && madeFor != null && !look.silverChariot) {
			return clip.withArmOf(madeFor.getOpposite(), clip.mirrored());
		}
		boolean otherHasToRest = arm != null && madeFor == null && clip.strokesArms();
		return usual(otherHasToRest ? resting(clip, arm.getOpposite(), stance) : clip, arm, stance);
	}

	private static RotpAnimDefinition resting(RotpAnimDefinition clip, HumanoidArm arm, Supplier<RotpAnimDefinition> stance) {
		RotpAnimDefinition atRest = stance.get();
		return atRest != null ? clip.withArmOf(arm, atRest) : clip;
	}

	static ActionAnimIdentifier withoutSide(ActionAnimIdentifier request) {
		return ActionAnimIdentifier.getOrCreate(withoutSide(request.name()), request.index(), request.isIdle());
	}

	private static String withoutSide(String name) {
		return name.endsWith(LEFT_SIDE) ? name.substring(0, name.length() - LEFT_SIDE.length())
				: name.endsWith(RIGHT_SIDE) ? name.substring(0, name.length() - RIGHT_SIDE.length()) : name;
	}

	private static String withoutLook(String name) {
		return name.startsWith(AnimationSet.RAPIERLESS_PREFIX) ? name.substring(AnimationSet.RAPIERLESS_PREFIX.length())
				: name.startsWith(AnimationSet.ARMORLESS_PREFIX) ? name.substring(AnimationSet.ARMORLESS_PREFIX.length()) : name;
	}
}
