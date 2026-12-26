package rotp.core.client.ui.hud_power;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;

import rotp.core.client.ui.utils.GuiItemIcon;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;

import net.minecraft.resources.ResourceLocation;

/**
 * 1.16 ActionsOverlayGui.renderActionIcon draws the icon of an action that cannot be used at half the hotbar's alpha and a
 * fifth of its brightness; the R775 look (12-22) keeps the alpha and a third of the brightness. The ARGB multiplier is
 * 0x80555555, applied to the hotbar tint (0xFFFFFFFF, or 0x40FFFFFF while the controls are disabled); the selection wheel
 * uses the same value.
 */
public final class UnusableAbilityIconTintSmokeTest {
	private UnusableAbilityIconTintSmokeTest() {}

	public static void main(String[] args) throws Exception {
		ResourceLocation namespace = ResourceLocation.fromNamespaceAndPath("rotp_test", "power");
		AbilityType<Ability> type = new AbilityType<>(ResourceLocation.fromNamespaceAndPath("rotp_test", "tint"), Ability::new);
		Ability ability = type.createInstance(new AbilityId(null, namespace, "tint"));
		AbilityConditionCheck usable = check(ability, ConditionCheck.POSITIVE);
		AbilityConditionCheck refused = check(ability, ConditionCheck.NEGATIVE);
		AbilityConditionCheck keepsHolding = check(ability, ConditionCheck.NEGATIVE_CONTINUE_HOLD);

		int opaque = 0xFFFFFFFF;
		int dimmedControls = 0x40FFFFFF;
		assertEquals(opaque, PowerHudControlsElement.abilityColor(opaque, usable), "a usable icon must keep the plain tint");
		assertEquals(0x80555555, PowerHudControlsElement.abilityColor(opaque, refused),
				"an unusable icon must be drawn at a third of its brightness and alpha 0.5");
		assertEquals(0x80555555, PowerHudControlsElement.abilityColor(opaque, keepsHolding),
				"an unusable icon must be drawn at a third of its brightness and alpha 0.5");
		assertEquals(0x20555555, PowerHudControlsElement.abilityColor(dimmedControls, refused),
				"the alpha of the unusable look must be scaled by the hotbar alpha");
		assertEquals(dimmedControls, PowerHudControlsElement.abilityColor(dimmedControls, usable),
				"a usable icon must keep the hotbar alpha");
		AbilityConditionCheck heldPressedAgain = check(ability, ConditionCheck.NEGATIVE_OWN_HELD_PRESSED_AGAIN);
		assertEquals(opaque, PowerHudControlsElement.abilityColor(opaque, heldPressedAgain),
				"1.16 drew the slot of the action its key holds usable while refusing its second press");
		// a slot's own check is never the queued condition, its drawn condition is: drawnCondition(null) keeps it here
		AbilityConditionCheck queued = check(ability, ConditionCheck.NEGATIVE_QUEUED);
		assertEquals(0xBFBFBFBF, PowerHudControlsElement.abilityColor(opaque, queued),
				"1.16 drew a queued action (NEGATIVE_QUEUEABLE) at brightness 0.75 and alpha 0.75");
		assertEquals(0x2FBFBFBF, PowerHudControlsElement.abilityColor(dimmedControls, queued),
				"the alpha of the queued look must be scaled by the hotbar alpha");

		// G6-D4: the Stand's row whose bare right click a held tagged item takes is drawn as an unusable slot, whatever its move
		PowerHudControlsElement.AbilityBindUI givenAway = new PowerHudControlsElement.AbilityBindUI();
		givenAway.ability = usable;
		givenAway.givenToItem = true;
		assertEquals(0x80555555, PowerHudControlsElement.slotColor(opaque, givenAway),
				"a row the held item takes must be drawn as an unusable slot");
		assertEquals(0x20555555, PowerHudControlsElement.slotColor(dimmedControls, givenAway),
				"a row the held item takes must fade with the disabled controls");
		givenAway.ability = refused;
		assertEquals(0x80555555, PowerHudControlsElement.slotColor(opaque, givenAway),
				"a refused move the held item takes must not be dimmed twice");
		givenAway.ability = usable;
		givenAway.givenToItem = false;
		assertEquals(opaque, PowerHudControlsElement.slotColor(opaque, givenAway), "a row the Stand keeps must keep its own tint");

		// owner 12-24: a skill whose time runs stays lit the whole time, whatever refuses its press meanwhile
		PowerHudControlsElement.AbilityBindUI running = new PowerHudControlsElement.AbilityBindUI();
		running.ability = refused;
		running.givenToItem = true;
		check(!PowerHudControlsElement.slotUsable(running), "a refused slot must be drawn unusable while no time runs");
		running.timeLeft = 0.01F;
		check(PowerHudControlsElement.slotUsable(running), "a slot must be drawn usable while its skill's time runs");
		for (boolean classic : new boolean[] { false, true }) {
			assertEquals(opaque, PowerHudControlsElement.slotColor(opaque, running, classic),
					"an icon must keep its full colour while its skill's time runs, classic=" + classic);
			assertEquals(dimmedControls, PowerHudControlsElement.slotColor(dimmedControls, running, classic),
					"a running skill's icon must fade with the disabled controls, classic=" + classic);
		}

		Path root = Path.of(System.getProperty("user.dir"));
		String wheel = read(root.resolve("src/main/java/rotp/core/client/ui/AbilitySelectionWheel.java"));
		int icon = wheel.indexOf("int iconColor = ");
		int iconEnd = wheel.indexOf(';', icon);
		check(icon >= 0 && iconEnd > icon
				&& wheel.substring(icon, iconEnd).contains("PowerHudControlsElement.abilityColor("),
				"the selection wheel must take the unusable icon tint from the hotbar rule");
		check(!wheel.contains("0xFF606060"), "the selection wheel still has its own unusable icon colour");
		int hovered = wheel.indexOf("sectorTint = AbilitySelectionVisualPolicies.selectionTint(");
		int hoveredEnd = wheel.indexOf(';', hovered);
		check(hovered >= 0 && hoveredEnd > hovered
				&& wheel.substring(hovered, hoveredEnd).contains("PowerHudControlsElement.drawnCondition(ability)"),
				"the selection wheel's hovered sector must go by the slot's drawn condition, as the hotbar's frames do");
		int tooltip = wheel.indexOf("hoveredSlot.getBaseBind(inputMethod)");
		int tooltipName = wheel.indexOf("abilityNames.add(", tooltip);
		check(tooltip >= 0 && tooltipName > tooltip, "the selection wheel tooltip loop was not found");
		String tooltipLoop = wheel.substring(tooltip, tooltipName);
		check(tooltipLoop.contains("abilityPath.getAbility()")
				&& tooltipLoop.indexOf("abilityPath.getAbility()") < tooltipLoop.indexOf("moveset.getAbility("),
				"the selection wheel must name the ability the slot resolves to, as its icon and 1.16 drawHotbarText do");

		// owner decision 2026-10-15: icons drawn from an item dim and fade like the others
		assertColor(new float[] { 1 / 3.0F, 1 / 3.0F, 1 / 3.0F, 128 / 255.0F },
				GuiItemIcon.shaderColor(PowerHudControlsElement.abilityColor(opaque, refused)),
				"an unusable item icon must be drawn with the unusable brightness and alpha");
		assertColor(new float[] { 1 / 3.0F, 1 / 3.0F, 1 / 3.0F, 0x20 / 255.0F },
				GuiItemIcon.shaderColor(PowerHudControlsElement.abilityColor(dimmedControls, refused)),
				"an unusable item icon must fade with the disabled controls");
		assertColor(new float[] { 1.0F, 1.0F, 1.0F, 0x40 / 255.0F }, GuiItemIcon.shaderColor(dimmedControls),
				"an item icon must fade with the disabled controls");
		check(GuiItemIcon.needsTranslucentPass(PowerHudControlsElement.abilityColor(opaque, refused)),
				"a half-transparent item icon must be drawn as translucent");
		check(!GuiItemIcon.needsTranslucentPass(opaque), "an opaque item icon must keep its own render type");
		for (String itemIcon : new String[] {
				"src/main/java/rotp/core/impl/stands/goldexperience/GoldExperienceRevertLifeformAbility.java",
				"src/main/java/rotp/core/impl/stands/_entitybase/StandBearingShotAbility.java" }) {
			String source = read(root.resolve(itemIcon));
			check(source.contains("canvas.item("), itemIcon + " must draw its item icon on the canvas the HUD hands it");
			check(!source.contains(".renderItem(") && !source.contains(".renderFakeItem(") && !source.contains("GuiItemIcon.render("),
					itemIcon + " still draws its item icon without the HUD colour");
		}
		String canvas = read(root.resolve("src/main/java/rotp/core/api/client/ClientAbilityIconCanvas.java"));
		int item = canvas.indexOf("public void item(");
		int itemEnd = canvas.indexOf("\t}\n", item);
		check(item >= 0 && itemEnd > item && canvas.substring(item, itemEnd).contains("GuiItemIcon.render(")
				&& canvas.substring(item, itemEnd).contains(", color);"),
				"the canvas must draw an item icon with the colour the HUD passes in");

		System.out.println("Unusable ability icon tint smoke test passed");
	}

	private static AbilityConditionCheck check(Ability ability, ConditionCheck condition) throws Exception {
		Constructor<AbilityConditionCheck> constructor = AbilityConditionCheck.class.getDeclaredConstructor(Ability.class);
		constructor.setAccessible(true);
		AbilityConditionCheck check = constructor.newInstance(ability);
		check.conditionCheck = condition;
		return check;
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static void assertEquals(int expected, int actual, String message) {
		if (expected != actual) {
			throw new AssertionError(message + ": expected 0x" + Integer.toHexString(expected)
					+ " but was 0x" + Integer.toHexString(actual));
		}
	}

	private static void assertColor(float[] expected, float[] actual, String message) {
		for (int i = 0; i < 4; i++) {
			if (Math.abs(expected[i] - actual[i]) > 1.0E-6F) {
				throw new AssertionError(message + ": expected " + java.util.Arrays.toString(expected)
						+ " but was " + java.util.Arrays.toString(actual));
			}
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
