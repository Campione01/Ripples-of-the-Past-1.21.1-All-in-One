package rotp.core.client.input.controlscheme;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import rotp.core.api.client.render.AbilityHotbarVisibility;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.Hotbar;
import rotp.core.client.input.controlscheme.ClientControlScheme.HotbarSlot;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.util.TriState;

/**
 * AbilityHotbarVisibility (coordinator, for GER's "show Eject the Arrow" client option): an ability an add-on's display
 * setting keeps off is not drawn on the skill bar or in the wheel and neither selects it, an unregistered one stays, and
 * nothing of the key path, the slot's binds or the saved layout changes. The slot rules run on hand-made slots with the
 * game's lookups swapped for the test's; the bar's call site is read from its source.
 */
public final class AbilityHotbarVisibilitySmokeTest {
	private static final String MAIN = "src/main/java/rotp/core/";
	private static final ResourceLocation POWER = ResourceLocation.fromNamespaceAndPath("rotp_test", "visibility_power");
	private static final long RUN = System.nanoTime();
	private static int checks;

	private AbilityHotbarVisibilitySmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Ability hotbar visibility smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		Ability eject = ability("eject", false);
		Ability punch = ability("punch", false);
		Ability variant = ability("variant", true);
		AtomicBoolean ejectShown = new AtomicBoolean(false);
		AtomicBoolean variantShown = new AtomicBoolean(false);
		AbilityHotbarVisibility.register(eject.abilityId, ejectShown::get);
		AbilityHotbarVisibility.register(variant.abilityId, variantShown::get);

		verifyApi(eject, punch, ejectShown);
		verifySlotModels(eject, punch, variant, ejectShown, variantShown);
		verifyBarAndWheel(eject, punch, ejectShown);
		verifyKeyPathUntouched(eject, ejectShown);
	}

	private static void verifyApi(Ability eject, Ability punch, AtomicBoolean ejectShown) {
		require(AbilityHotbarVisibility.isVisible(punch.abilityId) && AbilityHotbarVisibility.isVisible(null),
				"an ability no one registered is shown");
		require(!AbilityHotbarVisibility.isVisible(eject.abilityId), "a registered false keeps the ability off the bar and the wheel");
		require(AbilityHotbarVisibility.isVisible(new AbilityId(null, POWER, eject.abilityId.nameInMoveset() + "_other")),
				"only the registered ability is kept off");
		ejectShown.set(true);
		require(AbilityHotbarVisibility.isVisible(eject.abilityId), "the setting is read each time: turned back on, it shows");
		ejectShown.set(false);
		AbilityId failing = id("failing");
		AbilityHotbarVisibility.register(failing, () -> {
			throw new IllegalStateException("test: a broken setting");
		});
		require(AbilityHotbarVisibility.isVisible(failing) && AbilityHotbarVisibility.isVisible(failing),
				"a setting that fails leaves the ability shown, and the bar is still drawn");
		boolean refused = false;
		try {
			AbilityHotbarVisibility.register(eject.abilityId, () -> true);
		}
		catch (IllegalStateException e) {
			refused = true;
		}
		require(refused && !AbilityHotbarVisibility.isVisible(eject.abilityId), "a second registration is refused and changes nothing");
		boolean nulls = false;
		try {
			AbilityHotbarVisibility.register(null, () -> true);
		}
		catch (NullPointerException e) {
			nulls = true;
		}
		require(nulls, "an ability is required");
	}

	/** HotbarSlot#showAbility is the wheel's sectors, HotbarSlot#selectableAbility the bar's and the wheel's selection. */
	private static void verifySlotModels(Ability eject, Ability punch, Ability variant, AtomicBoolean ejectShown,
			AtomicBoolean variantShown) {
		Lookup lookup = new Lookup();
		InputMethod first = InputMethod.values()[0];
		InputMethod second = InputMethod.values()[1];

		HotbarSlot ejectSlot = new HotbarSlot(0);
		AbilityControlsEntry ejectEntry = lookup.base(ejectSlot, first, eject);
		require(ejectSlot.getBaseBind(first) == ejectEntry, "the test slot holds its base bind");
		require(lookup.show(ejectSlot) == null && lookup.select(ejectSlot) == null,
				"a slot whose ability is kept off draws nothing in the wheel and cannot be selected");
		ejectShown.set(true);
		require(lookup.show(ejectSlot) == lookup.of(eject) && lookup.select(ejectSlot) == lookup.of(eject),
				"with the setting on, the same slot is drawn and selected as before");
		ejectShown.set(false);

		HotbarSlot punchSlot = new HotbarSlot(1);
		lookup.base(punchSlot, first, punch);
		require(lookup.show(punchSlot) == lookup.of(punch) && lookup.select(punchSlot) == lookup.of(punch),
				"an unregistered ability's slot is drawn and selected");

		HotbarSlot shared = new HotbarSlot(2);
		lookup.base(shared, first, eject);
		lookup.base(shared, second, punch);
		require(lookup.show(shared) == lookup.of(punch) && lookup.select(shared) == lookup.of(punch),
				"a slot whose first ability is kept off shows and selects its other one");

		HotbarSlot withVariant = new HotbarSlot(3);
		lookup.base(withVariant, first, eject);
		lookup.variation(withVariant, first, variant);
		require(lookup.show(withVariant) == null && lookup.select(withVariant) == null,
				"the variation fallback asks the setting too: both kept off, nothing is drawn or selected");
		variantShown.set(true);
		require(lookup.show(withVariant) == lookup.of(variant) && lookup.select(withVariant) == lookup.of(variant),
				"a base kept off falls back to a shown variation, as a locked base does");
		variantShown.set(false);

		Predicate<AbilityControlsEntry> none = entry -> false;
		require(ejectSlot.showAbility(TriState.FALSE, lookup, none) == null && punchSlot.showAbility(TriState.FALSE, lookup, none) == lookup.of(punch)
						&& punchSlot.selectableAbility(TriState.FALSE, lookup, none) == null,
				"the setting is added to the rules, it replaces none: a locked slot is still drawn and not selected");
	}

	private static void verifyBarAndWheel(Ability eject, Ability punch, AtomicBoolean ejectShown) {
		require(!HotbarSlot.visibleOnBar(check(eject)) && HotbarSlot.visibleOnBar(check(punch)) && HotbarSlot.visibleOnBar(null),
				"the bar's gate follows the setting");
		ejectShown.set(true);
		require(HotbarSlot.visibleOnBar(check(eject)), "the bar's gate lets a shown ability through");
		ejectShown.set(false);
		String hud = compact(read("client/ui/hud_power/PowerHudControlsElement.java"));
		int rows = hud.indexOf("for(ClientControlScheme.HotbarSlotslot:hotbar.slots){");
		require(rows >= 0, "found the skill bar's hotbar rows");
		String hotbars = hud.substring(rows);
		String gate = "AbilityConditionCheckability=abilityEntry.getAbility();if(!HotbarSlot.visibleOnBar(ability)){continue;}"
				+ "AbilityBindUIbind=makeAbilityBindUI(key,null,";
		require(hotbars.contains(gate) && count(hud, "HotbarSlot.visibleOnBar(") == 1,
				"the skill bar asks the setting before it makes a slot's binding, in the hotbar rows only");
		String wheel = compact(read("client/ui/AbilitySelectionWheel.java"));
		require(wheel.contains("if(slot.showAbility()!=null){") && wheel.contains("abilities.selectableSlots(),"),
				"the wheel's sectors are the slots that show an ability, its picks the selectable ones");
		String scheme = compact(read("client/input/controlscheme/ClientControlScheme.java"));
		require(count(scheme, "&&visibleOnBar(ability)") == 2 && count(scheme, "&&visibleOnBar(checked)") == 1,
				"showAbility, selectableAbility and their variation fallback each ask the setting");
	}

	private static void verifyKeyPathUntouched(Ability eject, AtomicBoolean ejectShown) {
		ejectShown.set(false);
		Lookup lookup = new Lookup();
		HotbarSlot slot = new HotbarSlot(0);
		AbilityControlsEntry entry = lookup.base(slot, InputMethod.CLICK, eject);
		require(slot.getBinds().getFirst(KeyModifier.NONE, InputMethod.CLICK) == entry
						&& slot.getBinds().getAll(KeyModifier.NONE, InputMethod.CLICK).equals(List.of(entry)) && slot.hasAbility(entry.abilityName())
						&& entry.abilityName().equals(slot.layoutKey()),
				"the slot's key still resolves to the ability kept off the bar, and the layout still names it");
		Hotbar hotbar = new Hotbar(null, null);
		hotbar.layout.add(slot);
		hotbar.applyLayout(true);
		require(!slot.hidden && hotbar.slots.contains(slot), "the saved layout's hidden flag is not touched");
		String api = "AbilityHotbarVisibility";
		String gate = "visibleOnBar(";
		try (Stream<Path> files = Files.walk(Path.of(System.getProperty("user.dir")).resolve(MAIN))) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				String name = file.getFileName().toString();
				String text = Files.readString(file);
				if (text.contains(api) && !name.equals(api + ".java")) {
					require(name.equals("ClientControlScheme.java"), "only the hotbar slot asks the setting: " + name);
				}
				if (text.contains(gate)) {
					require(name.equals("ClientControlScheme.java") || name.equals("PowerHudControlsElement.java"),
							"the gate is asked by the slot rules and the bar alone, no key or network path: " + name);
				}
			}
		}
		catch (IOException e) {
			throw new IllegalStateException("AbilityHotbarVisibilitySmokeTest: " + e, e);
		}
		String scheme = read("client/input/controlscheme/ClientControlScheme.java");
		int slotClass = scheme.indexOf("public static class HotbarSlot {");
		int nextClass = scheme.indexOf("public static class InputsByKeyModifier {");
		require(scheme.indexOf(api + ".isVisible(") > slotClass && scheme.lastIndexOf(gate) < nextClass
						&& scheme.indexOf(gate) > slotClass,
				"in the control scheme only the hotbar slot's display queries ask it; the binds and the keys' map do not");
	}

	/** The game's per-entry lookups, swapped: each entry gives its ability's check; every entry counts as available. */
	private static final class Lookup implements Function<AbilityControlsEntry, AbilityConditionCheck> {
		private final Map<AbilityControlsEntry, AbilityConditionCheck> checks = new IdentityHashMap<>();
		private final Map<Ability, AbilityConditionCheck> byAbility = new IdentityHashMap<>();

		AbilityControlsEntry base(HotbarSlot slot, InputMethod method, Ability ability) {
			return declare(slot, null, method, ability);
		}

		AbilityControlsEntry variation(HotbarSlot slot, InputMethod method, Ability ability) {
			return declare(slot, InputKey.Modifier.SHIFT, method, ability);
		}

		private AbilityControlsEntry declare(HotbarSlot slot, InputKey.Modifier modifier, InputMethod method, Ability ability) {
			AbilityControlsEntry entry = new AbilityControlsEntry(null, ability.abilityId.nameInMoveset());
			checks.put(entry, of(ability));
			slot.getBinds().declare(modifier, method, entry);
			slot.getBinds().applyDeclaredMoves();
			return entry;
		}

		AbilityConditionCheck of(Ability ability) {
			return byAbility.computeIfAbsent(ability, AbilityHotbarVisibilitySmokeTest::check);
		}

		@Override
		public AbilityConditionCheck apply(AbilityControlsEntry entry) {
			return checks.get(entry);
		}

		AbilityConditionCheck show(HotbarSlot slot) {
			return slot.showAbility(TriState.FALSE, this, entry -> true);
		}

		AbilityConditionCheck select(HotbarSlot slot) {
			return slot.selectableAbility(TriState.FALSE, this, entry -> true);
		}
	}

	private static Ability ability(String name, boolean selectableAsVariation) {
		AbilityType<Ability> type = new AbilityType<>(ResourceLocation.fromNamespaceAndPath("rotp_test", "visibility_" + name),
				(abilityType, abilityId) -> selectableAsVariation ? new Ability(abilityType, abilityId) {
					@Override
					public boolean canSelectHotbarSlotAsVariation() {
						return true;
					}
				} : new Ability(abilityType, abilityId));
		return type.createInstance(id(name));
	}

	// a name ending in digits would be a sub ability's
	private static AbilityId id(String name) {
		return new AbilityId(null, POWER, name + "_" + Long.toString(RUN, 36) + "_test");
	}

	private static AbilityConditionCheck check(Ability ability) {
		try {
			Constructor<AbilityConditionCheck> constructor = AbilityConditionCheck.class.getDeclaredConstructor(Ability.class);
			constructor.setAccessible(true);
			return constructor.newInstance(ability);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("AbilityHotbarVisibilitySmokeTest: " + e, e);
		}
	}

	private static int count(String text, String part) {
		int n = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			n++;
		}
		return n;
	}

	/** The source without its line comments and white space. */
	private static String compact(String text) {
		return text.replaceAll("//[^\n]*", "").replaceAll("\\s+", "");
	}

	private static String read(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve(MAIN).resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("AbilityHotbarVisibilitySmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("AbilityHotbarVisibilitySmokeTest: " + message);
		}
		checks++;
	}
}
