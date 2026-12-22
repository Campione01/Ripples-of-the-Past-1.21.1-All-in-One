package rotp.core.client.input.controlscheme;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyModifier;

/**
 * The player's variation key (jojo_ripples.key.variation): what a moveset's declared Modifier.SHIFT means.
 * Left and right count as one key when the setting is a physical modifier, as in NeoForge.
 */
public final class VariationKey {
	public static final KeyModifier DEFAULT_MODIFIER = KeyModifier.CONTROL;
	/** Only used when preserving the legacy KeyModifier projection. */
	public static final KeyModifier BORROWED_MODIFIER = KeyModifier.ALT;

	@Nullable private static KeyMapping mapping;

	private VariationKey() {}

	public static void useMapping(@Nullable KeyMapping keyMapping) {
		mapping = keyMapping;
	}

	/** The physical modifier configured for Variation, if the key is a physical modifier. */
	static KeyModifier physicalModifier() {
		return mapping != null ? KeyModifier.getKeyModifier(mapping.getKey()) : DEFAULT_MODIFIER;
	}

	/** A declared CONTROL keeps its existing Shift alternative while Variation is bound to Ctrl. */
	static KeyModifier declaredControlModifier() {
		return physicalModifier() == KeyModifier.CONTROL ? KeyModifier.SHIFT : KeyModifier.CONTROL;
	}

	@ApiStatus.Internal
	public static boolean matches(InputConstants.Key key) {
		if (isUnknown(key)) {
			return false;
		}
		KeyModifier physical = physicalModifier();
		return (mapping != null && key.equals(mapping.getKey()))
				|| (physical != KeyModifier.NONE && KeyModifier.getKeyModifier(key) == physical);
	}

	/** InputConstants.UNKNOWN without loading InputConstants, whose static setup needs the GLFW natives. */
	static boolean isUnknown(InputConstants.Key key) {
		return key.getType() == InputConstants.Type.KEYSYM && key.getValue() == GLFW.GLFW_KEY_UNKNOWN;
	}

	@ApiStatus.Internal
	public enum InputModifier {
		NONE(KeyModifier.NONE),
		SHIFT(KeyModifier.SHIFT),
		CONTROL(KeyModifier.CONTROL),
		ALT(KeyModifier.ALT),
		VARIATION(KeyModifier.NONE);

		private final KeyModifier physical;

		InputModifier(KeyModifier physical) {
			this.physical = physical;
		}

		public KeyModifier physical() {
			return physical;
		}

		public static InputModifier of(KeyModifier modifier) {
			return switch (modifier) {
				case NONE -> NONE;
				case SHIFT -> SHIFT;
				case CONTROL -> CONTROL;
				case ALT -> ALT;
			};
		}
	}

	@ApiStatus.Internal
	public record HeldModifiers(KeyModifier physical, boolean variationHeld, boolean variationLast) {
		public static final HeldModifiers NONE = new HeldModifiers(KeyModifier.NONE, false, false);

		public InputModifier primary() {
			return variationLast ? InputModifier.VARIATION : InputModifier.of(physical);
		}

		public InputModifier secondary() {
			if (!variationHeld) {
				return InputModifier.NONE;
			}
			return variationLast ? InputModifier.of(physical) : InputModifier.VARIATION;
		}
	}

	/** Compatibility projection for callers that still accept only NeoForge's modifier enum. */
	public static KeyModifier modifier() {
		return mapping != null ? modifierOf(mapping.getKey()) : DEFAULT_MODIFIER;
	}

	public static KeyModifier modifierOf(InputConstants.Key variationKey) {
		KeyModifier modifier = KeyModifier.getKeyModifier(variationKey);
		return modifier != KeyModifier.NONE ? modifier : BORROWED_MODIFIER;
	}

	/** Compatibility projection for callers that compare the result to {@link #modifier()}. */
	public static KeyModifier heldAs(InputConstants.Key heldKey) {
		return mapping != null ? heldAs(heldKey, mapping.getKey()) : KeyModifier.getKeyModifier(heldKey);
	}

	public static KeyModifier heldAs(InputConstants.Key heldKey, InputConstants.Key variationKey) {
		if (heldKey.equals(variationKey)) {
			return modifierOf(variationKey);
		}
		KeyModifier modifier = KeyModifier.getKeyModifier(heldKey);
		return modifier == BORROWED_MODIFIER && isBorrowing(variationKey) ? KeyModifier.NONE : modifier;
	}

	public static boolean isBorrowing() {
		return mapping != null && isBorrowing(mapping.getKey());
	}

	public static boolean isBorrowing(InputConstants.Key variationKey) {
		return !KeyModifier.isKeyCodeModifier(variationKey);
	}

	/** The key's name for the HUD's own texts. */
	public static Component displayName() {
		return VariationKeyName.get();
	}

	public static String mappingName() {
		return "jojo_ripples.key.variation";
	}
}
