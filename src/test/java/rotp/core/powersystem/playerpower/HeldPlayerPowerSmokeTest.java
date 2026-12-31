package rotp.core.powersystem.playerpower;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import rotp.core.powersystem.Power;

/**
 * The view of one held type extends PlayerPower but keeps no state: a public method it does not hand on answers from its own
 * empty fields. Every one is therefore overridden there or named here.
 */
public final class HeldPlayerPowerSmokeTest {
	/** Inherited code that only asks overridden methods, the type's hooks, the user or the view's own moveset. */
	private static final Set<String> INHERITED = Set.of(
			"getUser()", "getPowerClass()", "getName()", "addEnergy(float)",
			"canUsePower()", "canUsePower(AbilityId)", "canUsePower(Ability)", "canGetPower(PlayerPowerType)",
			"getCurTypeData()", "getCurTypeData(Supplier)", "getDataForAbility(Ability)", "getDataForPowerType(ResourceLocation)",
			"getMoveset()", "updateAvailableMoves()", "recomputeAvailableMoves()",
			"getAbility(String)", "isAbilityUnlocked(String)", "resetAbilityCooldowns()", "snapshotReversibleSlot()",
			"getTargetResolveMultiplier(StandPower)",
			"getStandMaxStaminaFactor(StandPower)", "getStandStaminaRegenFactor(StandPower)",
			"isLeapUnlocked()", "canLeap()", "onLeap()", "leapStrength()", "strongestLeapStrength()", "leapingPower()",
			"getLeapCooldownPeriod()");

	private HeldPlayerPowerSmokeTest() {}

	public static void run() {
		Set<String> asked = new TreeSet<>(open(Power.class));
		asked.addAll(open(PlayerPower.class));
		Set<String> handedOn = open(HeldPlayerPower.class);

		Set<String> forgotten = new TreeSet<>(asked);
		forgotten.removeAll(handedOn);
		forgotten.removeAll(INHERITED);
		check(forgotten.isEmpty(), "HeldPlayerPower neither overrides nor knowingly inherits " + forgotten);

		Set<String> gone = new TreeSet<>(INHERITED);
		gone.removeAll(asked);
		check(gone.isEmpty(), "no longer methods of a PlayerPower: " + gone);
	}

	private static Set<String> open(Class<?> type) {
		return Arrays.stream(type.getDeclaredMethods())
				.filter(method -> !method.isSynthetic() && Modifier.isPublic(method.getModifiers())
						&& !Modifier.isStatic(method.getModifiers()) && !Modifier.isFinal(method.getModifiers()))
				.map(HeldPlayerPowerSmokeTest::signature)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	private static String signature(Method method) {
		return method.getName() + Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName)
				.collect(Collectors.joining(",", "(", ")"));
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
