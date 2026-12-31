package rotp.core.client.input;

import javax.annotation.Nullable;

import rotp.core.client.input.controlscheme.BarWheelRules;
import rotp.core.client.input.controlscheme.BarWheelRules.Choice;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.HiddenBar;
import rotp.core.core.JojoMod;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The skill bar put out of sight (owner 12-31): for the eye alone. The bar stays the chosen one, and its skills, their keys and
 * the mouse buttons act as if it were drawn; so nothing but its drawing may ask this class. It is neither no bar
 * ({@link BarWheelRules#NONE}) nor the hotkeys switched off ({@link InputHandler#inputsDisabled}). Client side.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SkillBarHiding {
	private static final HiddenBar<Shown> BAR = new HiddenBar<>();

	private record Shown(Choice bar, @Nullable String group) {}

	private SkillBarHiding() {}

	private static Shown shown() {
		ClientControlScheme controls = InputHandler.getInstance().getActiveControlScheme();
		return new Shown(SkillBarChoices.shown(), controls != null ? controls.getCurGroup().internalName : null);
	}

	/** Hides the bar that is shown, or shows it again. */
	public static void toggle() {
		BAR.toggle(shown());
	}

	/** The player has chosen a bar, be it the one that is hidden. */
	public static void show() {
		BAR.show();
	}

	public static boolean isHidden() {
		return BAR.any() && BAR.isHidden(shown());
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (InputHandler.getInstance() != null) {
			isHidden();
		}
	}

	/** A respawn or another dimension. */
	@SubscribeEvent
	public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
		show();
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		show();
	}
}
