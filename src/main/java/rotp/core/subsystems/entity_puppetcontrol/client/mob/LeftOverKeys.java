package rotp.core.subsystems.entity_puppetcontrol.client.mob;

import java.util.HashSet;
import java.util.Set;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.Input;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/**
 * Keys held to move somebody else's body are not meant for one's own: when the view comes back, often without a word, they
 * do nothing until they are let go, so that nobody walks off a cliff or strikes who stands in front of them.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class LeftOverKeys {
	private static final Set<KeyMapping> HELD = new HashSet<>();

	private LeftOverKeys() {}

	static void takeNote(Options options) {
		for (KeyMapping key : new KeyMapping[] { options.keyUp, options.keyDown, options.keyLeft, options.keyRight,
				options.keyJump, options.keyShift }) {
			if (key.isDown()) {
				HELD.add(key);
			}
		}
		options.keyAttack.setDown(false);
		options.keyUse.setDown(false);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void leaveThemOut(MovementInputUpdateEvent event) {
		if (HELD.isEmpty()) {
			return;
		}
		HELD.removeIf(key -> !key.isDown());
		if (ClientEntityController.getInstance() != null) {
			return;
		}
		Options options = Minecraft.getInstance().options;
		Input input = event.getInput();
		if (HELD.contains(options.keyUp)) {
			input.up = false;
			input.forwardImpulse = Math.min(input.forwardImpulse, 0.0F);
		}
		if (HELD.contains(options.keyDown)) {
			input.down = false;
			input.forwardImpulse = Math.max(input.forwardImpulse, 0.0F);
		}
		if (HELD.contains(options.keyLeft)) {
			input.left = false;
			input.leftImpulse = Math.min(input.leftImpulse, 0.0F);
		}
		if (HELD.contains(options.keyRight)) {
			input.right = false;
			input.leftImpulse = Math.max(input.leftImpulse, 0.0F);
		}
		if (HELD.contains(options.keyJump)) {
			input.jumping = false;
		}
		if (HELD.contains(options.keyShift)) {
			input.shiftKeyDown = false;
		}
	}
}
