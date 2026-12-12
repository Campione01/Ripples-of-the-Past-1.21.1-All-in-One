package rotp.core.client.ui.hud_power;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.client.input.controlscheme.VariationKey.InputModifier;
import rotp.core.client.input.controlscheme.VariationKeyName;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;

/**
 * 1.16 ActionsOverlayGui.resolveVisibleActionInSlot: a hotbar slot showed its Shift variation while Shift was held,
 * whatever the power, so a Stand hotbar shows what the variation key + the use key will actually do (the input side
 * already resolves a Stand hotbar with the held modifier). A locked variation leaves the base (HotbarShiftFallbackSmokeTest).
 */
public final class StandHotbarShiftDisplaySmokeTest {
	private StandHotbarShiftDisplaySmokeTest() {}

	public static void run() {
		check(PowerHudControlsElement.hotbarDisplayModifier(true, InputModifier.VARIATION) == InputModifier.VARIATION,
				"a Stand hotbar must show its variations while the variation key is held");
		for (InputModifier other : new InputModifier[] { InputModifier.NONE, InputModifier.SHIFT, InputModifier.CONTROL,
				InputModifier.ALT }) {
			check(PowerHudControlsElement.hotbarDisplayModifier(true, other) == InputModifier.NONE,
					"a physical " + other + " chord leaves a Stand hotbar on its base abilities");
		}
		for (InputModifier any : InputModifier.values()) {
			check(PowerHudControlsElement.hotbarDisplayModifier(false, any) == any, "other hotbars keep following the route");
		}
		verifyRouteLabels();

		String hud = squash(read("src/main/java/rotp/core/client/ui/hud_power/PowerHudControlsElement.java"));
		check(hud.contains(squash("InputModifier slotRoute = hotbarDisplayModifier(standHotbarDisplay, slot.getBinds().resolveModifier(held));"))
				&& hud.contains(squash("AbilityControlsEntry abilityEntry = slot.getBinds().getFirst(slotRoute, inputMethod);"))
				&& !hud.contains(squash("slot.getBaseBind(inputMethod)")),
				"the hotbar HUD must resolve every hotbar slot with the route its press takes");
		check(hud.contains(squash("InputModifier route = bindsForInputMethod.resolveModifier(held);"))
				&& hud.contains(squash("List<AbilityControlsEntry> boundAbilities = binds.getAll(route, inputMethod);"))
				&& hud.contains(squash("TemporalSuspensionClientState.Slot temporal = binds.resolveTemporal(route);")),
				"a key's row must show the route its press takes");
		check(hud.contains(squash("input.getInputModifier();")) && !hud.contains(squash("input.getKeyModifier();")),
				"a bar's own chord must be named as it was saved");
		String editor = squash(read("src/main/java/rotp/core/client/ui/screen_jojomenu/ControlSchemeScreen.java"));
		check(editor.contains(squash("getKeyName(key, key.keyName(), bind.input.getInputModifier())")),
				"the controls editor must name a saved chord as saved");
	}

	// P-CORE-01: with Variation on a letter (which borrows Alt for old lookups) a saved Alt chord still reads Alt, and only
	// the Variation route reads the Variation key
	private static void verifyRouteLabels() {
		KeyMapping setting = new KeyMapping("test.display_variation_label", KeyConflictContext.IN_GAME,
				InputConstants.Type.KEYSYM, 86, "test.controls");
		VariationKey.useMapping(setting);
		VariationKeyName.use(() -> Component.literal("V"));
		try {
			ClientKey key = ClientKey.make(InputConstants.Type.KEYSYM, 82);
			Component alt = PowerHudControlsElement.getKeyName(key, Component.literal("R"), InputModifier.ALT);
			String altKey = ((TranslatableContents) KeyModifier.ALT.getCombinedName(key.getVanillaKey(), Component::empty)
					.getContents()).getKey();
			check(alt.getContents() instanceof TranslatableContents contents && contents.getKey().equals(altKey)
					&& !literals(alt).contains("V"), "a saved Alt chord must read Alt, not the Variation key: " + literals(alt));
			Component variation = PowerHudControlsElement.getKeyName(key, Component.literal("R"), InputModifier.VARIATION);
			check(literals(variation).equals("V + R"), "the Variation route must read the Variation key: " + literals(variation));
			check(PowerHudControlsElement.getModifierName(InputModifier.ALT) != null
					&& !literals(PowerHudControlsElement.getModifierName(InputModifier.ALT)).contains("V"),
					"the short name of a physical Alt chord must not be the Variation key");
			check(literals(PowerHudControlsElement.getKeyName(key, Component.literal("R"), InputModifier.NONE)).equals("R"),
					"a key with no chord is named as it is");
		}
		finally {
			VariationKey.useMapping(null);
			VariationKeyName.use(() -> Component.translatable("jojo_ripples.key.variation"));
		}
	}

	// getString() on a translatable text loads the vanilla language file, which this JavaExec does not have
	private static String literals(Component component) {
		StringBuilder text = new StringBuilder();
		if (component.getContents() instanceof PlainTextContents plain) {
			text.append(plain.text());
		}
		else if (component.getContents() instanceof TranslatableContents translatable) {
			for (Object arg : translatable.getArgs()) {
				text.append(arg instanceof Component nested ? literals(nested) : String.valueOf(arg));
			}
		}
		for (Component sibling : component.getSiblings()) {
			text.append(literals(sibling));
		}
		return text.toString();
	}

	private static String read(String relativePath) {
		Path path = Path.of(System.getProperty("user.dir")).resolve(relativePath);
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static String squash(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
