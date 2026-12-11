package rotp.addons.tusk.client.spin;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;

/**
 * Particles of a golden ACT4 moving through another Stand's stopped time keep ticking while the core holds every
 * other particle still (0.8.0 CavalryParticleTicker and CavalryParticleEvents). The particle engine implements it.
 */
public interface TuskStoppedParticles {
    void rotp_t$tickStoppedParticles();

    @EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
    final class Ticker {
        private Ticker() {}

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void tick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && !mc.isPaused() && mc.particleEngine instanceof TuskStoppedParticles stopped) {
                stopped.rotp_t$tickStoppedParticles();
            }
        }
    }
}
