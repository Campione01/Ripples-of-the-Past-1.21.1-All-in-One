package rotp.core.impl.stands.hierophant.client;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.View;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.hierophant.PuppetGrip;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Hierophant Green inside this client's own player, as the server told it last and counted on since. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class PuppetedSelf {
	private static final PuppetGrip GRIP = new PuppetGrip();
	@Nullable private static View told;

	private PuppetedSelf() {}

	/** Null while it is not there. */
	@Nullable
	static PuppetGrip grip() {
		return told != null ? GRIP : null;
	}

	/** Whether it moves the body now and does not only sit in it. */
	static boolean isMoved() {
		return told != null && told.walkShare() > 0.0F;
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		LocalPlayer player = Minecraft.getInstance().player;
		View view = player != null ? PlayerSteering.view(player) : null;
		if (view == null || !view.source().equals(ModStandAbilities.EFFECT_HG_PUPPET.getId())) {
			told = null;
		}
		else if (!view.equals(told)) {
			told = view;
			GRIP.hear(view.ticksLeft(), view.struggleShare());
		}
		else if (!TimeStopState.shouldFreezeClientEntity(player)) {
			GRIP.tick();
		}
	}
}
