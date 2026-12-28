package rotp.core.client.hitfeel;

import rotp.core.api.client.camera.CameraShake;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** HitFeel on this client: the damage events it hears, the holds it makes, and the camera shake it draws. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class HitFeelClient {
	private static final HitFeel FEEL = new HitFeel();
	private static final float[] ANGLES = new float[3];

	private HitFeelClient() {}

	/** A damage event this client received (LivingEntity.handleDamageEvent); does nothing with both settings off. */
	public static void onDamageEvent(LivingEntity victim, DamageSource source) {
		HitFeel.Options options = HitFeel.Options.of(settings());
		if (!options.any()) {
			return;
		}
		StandEntity stand = HitFeel.attacker(source);
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (stand == null || player == null) {
			return;
		}
		LivingEntity user = stand.getUser();
		Entity camera = mc.getCameraEntity();
		StandEntity ownStand = StandPower.getOptional(player).map(StandPower::getSummonedStandEntity).orElse(null);
		HitFeel.Reaction reaction = FEEL.react(options,
				new HitFeel.Hit(stand.getId(), user != null ? user.getId() : -1, victim.getId(), HitFeel.kind(stand)),
				new HitFeel.Viewer(player.getId(), camera != null ? camera.getId() : player.getId(),
						ownStand != null ? ownStand.getId() : -1),
				Util.getMillis());
		if (reaction.holdMillis() > 0) {
			long now = Util.getNanos();
			for (int id : reaction.held()) {
				HitStop.hold(id, reaction.holdMillis() * 1_000_000L, now);
			}
		}
		if (reaction.shake() > 0.0F) {
			CameraShake.request(reaction.shake(), reaction.shakeTicks());
		}
	}

	@SubscribeEvent
	public static void onFrame(RenderFrameEvent.Pre event) {
		HitStop.frame(Util.getNanos());
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (!Minecraft.getInstance().isPaused()) {
			CameraShake.client().tick();
		}
	}

	@SubscribeEvent
	public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
		CameraShake.Shakes shakes = CameraShake.client();
		if (shakes.isEmpty()) {
			return;
		}
		ClientModSettings.Settings settings = settings();
		if (settings == null || !settings.cameraShake) {
			shakes.clear();
			return;
		}
		float distortion = Minecraft.getInstance().options.screenEffectScale().get().floatValue();
		if (shakes.angles((float) event.getPartialTick(), settings.cameraShakeStrength, distortion, ANGLES)) {
			event.setPitch(event.getPitch() + ANGLES[0]);
			event.setYaw(event.getYaw() + ANGLES[1]);
			event.setRoll(event.getRoll() + ANGLES[2]);
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		FEEL.clear();
		HitStop.clear();
		CameraShake.client().clear();
	}

	private static ClientModSettings.Settings settings() {
		return ClientModSettings.getInstance() != null ? ClientModSettings.getSettingsReadOnly() : null;
	}
}
