package rotp.addons.d4c.client;

import java.util.HashMap;
import java.util.Map;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.network.AnnihilationMarkPayload;
import rotp.addons.d4c.network.DevilPalmMarkerPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Client presentation of the Corpse Finder's Devil's Palm marker. */
@EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
public final class D4CSaintCorpseClient {
    private static final double MARKER_HEIGHT = 35.0D;

    private static final Map<BlockPos, Particle> MARKERS = new HashMap<>();

    private D4CSaintCorpseClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        MARKERS.values().removeIf(particle -> particle == null || !particle.isAlive());
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        MARKERS.clear();
        D4CPhase2BService.acceptClientMark(AnnihilationMarkPayload.NONE);
    }

    /** One devil_sky marker per structure, 35 blocks above it. */
    public static void acceptDevilPalmMarker(DevilPalmMarkerPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || MARKERS.containsKey(payload.pos())) {
            return;
        }
        BlockPos pos = payload.pos();
        Particle particle = mc.particleEngine.createParticle(
                D4CAddon.DEVIL_SKY.get(),
                pos.getX() + 0.5D,
                pos.getY() + MARKER_HEIGHT,
                pos.getZ() + 0.5D,
                0.0D, 0.0D, 0.0D);
        if (particle != null) {
            MARKERS.put(pos.immutable(), particle);
        }
    }
}
