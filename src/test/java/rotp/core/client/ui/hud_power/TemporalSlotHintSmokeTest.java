package rotp.core.client.ui.hud_power;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.VariationKey.InputModifier;

import net.neoforged.neoforge.client.settings.KeyModifier;

/**
 * R773 FE redo of the TS-SUSPEND frontend: the hold border is drawn over the selection frame, the slot's names come from the
 * Stand skin, and the crosshair marks the minimum charge red and a full charge that earns Temporary Cancel gold.
 */
public final class TemporalSlotHintSmokeTest {
	private TemporalSlotHintSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		verifyCrosshairColours();
		verifyHudWiring();
		verifyUnboundKeyNamed();
	}

	// the skill bar names "use ability" every frame: unbound, its key is null (ClientInputBind.getKey)
	private static void verifyUnboundKeyNamed() {
		require(PowerHudControlsElement.getKeyName((ClientKey) null) == PowerHudControlsElement.NOT_BOUND
						&& PowerHudControlsElement.getKeyName(null, KeyModifier.NONE) == PowerHudControlsElement.NOT_BOUND
						&& PowerHudControlsElement.getKeyName(null, InputModifier.VARIATION) == PowerHudControlsElement.NOT_BOUND,
				"an unbound key reads as not bound");
	}

	private static void verifyCrosshairColours() {
		WindupIndicator charge = new WindupIndicator();
		charge.maxValue = 30;
		charge.minValue = 15;
		require(charge.belowMinimum(0.4F) && !charge.belowMinimum(0.5F) && !charge.belowMinimum(1.0F),
				"the fill is red only short of the half-charge mark");
		WindupIndicator plain = new WindupIndicator();
		plain.maxValue = 20;
		require(!plain.belowMinimum(0.1F), "a fill with no minimum is never red");
		require(charge.flashRgb() == 0xFFFFFF, "a charge that earns no Temporary Cancel flashes white as before");
		charge.fullUnlocksTemporaryCancel = true;
		require(charge.flashRgb() == 0xFFD24A, "a charge that earns Temporary Cancel flashes gold");
		WindupIndicator copy = new WindupIndicator();
		copy.copyFrom(charge);
		require(copy.fullUnlocksTemporaryCancel, "the crosshair's copy keeps the gold flash");
	}

	private static void verifyHudWiring() {
		String hud = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		int frame = hud.indexOf("yieldedSelectionTint(hotbar,green?alpha:selectionTint));");
		int border = hud.indexOf("renderTemporalHoldBorder(guiGraphics,x,y,slot.sprite,partialTick,alpha);");
		require(frame >= 0 && border > frame, "the hotbar draws the hold border after the selection frame that hid it");
		require(hud.contains("ClassicHotbar.drawSelection(guiGraphics.pose(),green,x,y,green?alpha:frameTint);}"
				+ "renderTemporalHoldBorder(guiGraphics,x,y,ability,partialTick,alpha);"), "so does a key's own row");
		String renderAbility = between(hud, "publicstaticvoidrenderAbility(", "privatestaticvoidrenderAbilityCooldownOverlay(");
		require(!renderAbility.contains("renderTemporalHoldBorder") && !between(hud, "privatestaticvoidrenderTemporalProgress(",
				"publicstaticvoidrenderTemporalHoldBorder(").contains("drainBorder"), "the icon pass no longer draws the border under the frame");

		require(hud.contains("temporalActionName(bindUI.temporal,bindUI.temporal.action())")
				&& hud.contains("temporalActionName(temporal,temporal.action())")
				&& !hud.contains("Component.translatable(temporal.actionTranslationKey())")
				&& !hud.contains("Component.translatable(bindUI.temporal.actionTranslationKey())"),
				"the tooltip and the slot name the temporal action through the Stand skin");
		require(between(hud, "staticComponenttemporalActionName(", "//Howthebaseabilityisbound").contains("returnskin.translatable(key);"),
				"the skin's text wins, as for an ability's own name");

		// the hint names the switch key as the controls screen does: the core's key label, vanilla's display name (an upper-case C)
		require(hud.contains("settings.abilitySelectionScroll),getKeyName(boundKey,hotbar.switchAbilityKey.getInputModifier()));"),
				"the bar's hint does not name the switch key with the HUD's key label");
		require(hud.contains("publicstaticComponentgetKeyName(@NullableClientKeykey,KeyModifiermodifier){returngetKeyName(key,getKeyName(key),modifier,true);}")
				&& between(hud, "publicstaticComponentgetKeyName(ClientKeykey){", "publicstaticfinalComponentCONTROL=")
						.contains("returnShortenText.shortenIfAble(key.keyName());"),
				"the HUD's key label is not the key's own name");
		require(compact(source("client/input/controlscheme/ClientKey.java")).contains("caseKEYBOARD_MOUSE->getVanillaKey().getDisplayName();"),
				"a key's name is not vanilla's display name, the one the controls screen shows");

		String crosshair = compact(source("client/ui/hud_power/WindupAtCrosshair.java"));
		require(crosshair.contains("booleanbelowMinimum=_renderWindup.belowMinimum(heldActionRatio);")
				&& crosshair.contains("belowMinimum?WindupIndicator.BELOW_MINIMUM_TINT:BlitFloat.NO_TINT"), "the fill under the mark is red");
		require(crosshair.contains("ARGB.color(alpha,_renderWindup.flashRgb())"), "the full-charge flash takes the indicator's colour");
		require(compact(source("impl/stands/theworld/TimeStopAbility.java")).contains(
				"indicator.fullUnlocksTemporaryCancel=clientPlayerinstanceofPlayer&&JojoModConfig.getCommonConfigInstance(true)"
						+ ".timeStopSuspensionSettings().maxSuspensions()>0;"), "a time stop's full charge earns gold while suspensions are on");
		require(compact(source("client/ui/hud_power/PowerHud.java")).contains("activeActionWindup.fullUnlocksTemporaryCancel=false;"),
				"the shared indicator forgets the last ability's gold before it asks the next");
	}

	private static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start >= 0 ? text.indexOf(to, start) : -1;
		require(start >= 0 && end > start, "cannot find " + from + " .. " + to);
		return text.substring(start, end);
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("TemporalSlotHintSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("TemporalSlotHintSmokeTest: " + message);
		}
	}
}
