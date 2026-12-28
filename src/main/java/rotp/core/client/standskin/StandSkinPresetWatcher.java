package rotp.core.client.standskin;

import java.util.Optional;

import rotp.core.config.client.StandSkinPresets;
import rotp.core.core.JojoMod;
import rotp.core.network.c2s.ClSetStandSkinPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A Stand the player gains puts on the skin picked ahead for it (StandSkinPresets), through the skins tab's own request to
 * the server, which keeps nothing of the picks.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class StandSkinPresetWatcher {
	private static final StandSkinPresetRules.GainWatch WATCH = new StandSkinPresetRules.GainWatch();

	private StandSkinPresetWatcher() {}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft minecraft = Minecraft.getInstance();
		StandPower power = minecraft.player != null && minecraft.getConnection() != null ? PowerClass.STAND.get(minecraft.player) : null;
		Optional<StandInstance> stand = power != null ? power.getStandInstance() : Optional.empty();
		ResourceLocation gained = WATCH.tick(power, stand.map(StandInstance::getStandId).orElse(null));
		if (gained != null) {
			putOnPreset(gained, stand.get().getSelectedSkin());
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		WATCH.reset();
	}

	private static void putOnPreset(ResourceLocation standId, Optional<ResourceLocation> selectedSkin) {
		StandSkinPresetRules.skinToPutOn(StandSkinPresets.of(standId), standId, selectedSkin,
						skinId -> StandSkinsLoader.getInstance().getStandSkinsView(standId).stream().anyMatch(skin -> skin.skinId.equals(skinId)))
				.ifPresent(skin -> PacketDistributor.sendToServer(new ClSetStandSkinPacket(Optional.of(skin), standId)));
	}
}
