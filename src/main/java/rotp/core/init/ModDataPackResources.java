package rotp.core.init;

import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerQuotasPayload;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public class ModDataPackResources {

	@SubscribeEvent
	public static void addDataPackManagers(/*AddServerReloadListenersEvent*/AddReloadListenerEvent event) {
//		event.addListener(JojoMod.resLoc("stands"), DataDrivenStandsLoader.getDatapackStandsLoader());
		event.addListener(DataDrivenStandsLoader.getDatapackStandsLoader());
		// after the data-driven Stands: a tag may list one of them
		event.addListener(new SimpleTagLoader());
	}
	
	@SubscribeEvent
	public static void syncDataPack(OnDatapackSyncEvent event) {
		MinecraftServer server = event.getPlayerList().getServer();
		DataDrivenStandsLoader.syncDatapackTo(event.getRelevantPlayers(), server);
		SimpleTagLoader.sendTo(event.getRelevantPlayers());
		SinnerQuotasPayload sinnerQuotas = new SinnerQuotasPayload(SinnerQuotas.current());
		event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, sinnerQuotas));
		if (event.getPlayer() == null) {
			event.getRelevantPlayers().filter(player -> player.hasData(ModDataAttachmentTypes.GE_LIFEFORM_STATE))
					.forEach(player -> GoldExperienceLifeformState.get(player).syncToPlayer(player));
		}
	}
	
}
