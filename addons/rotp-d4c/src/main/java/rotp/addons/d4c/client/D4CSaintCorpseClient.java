package rotp.addons.d4c.client;

import java.util.HashMap;
import java.util.Map;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.network.AnnihilationMarkPayload;
import rotp.addons.d4c.network.DevilPalmMarkerPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Held eye use and the Corpse Finder's Devil's Palm marker. */
@EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
public final class D4CSaintCorpseClient {
    private static final double MARKER_HEIGHT = 35.0D;

    private static final Map<BlockPos, Particle> MARKERS = new HashMap<>();
    private static Item heldEye;

    private D4CSaintCorpseClient() {}

    @SubscribeEvent
    public static void onEyeUse(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() == Minecraft.getInstance().player && event.getItem().has(D4CSaintCorpse.SEALED_STAND.get())
                && D4CSaintCorpse.isEye(event.getItem().getItem())) {
            heldEye = event.getItem().getItem();
        }
    }

    // Vanilla repeats Use while the button stays down, even after a release or a change of sneak state.
    @SubscribeEvent
    public static void onRepeatedUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (heldEye != null && event.isUseItem() && Minecraft.getInstance().player.getItemInHand(event.getHand()).is(heldEye)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (heldEye != null && !Minecraft.getInstance().options.keyUse.isDown()) heldEye = null;
        MARKERS.values().removeIf(particle -> particle == null || !particle.isAlive());
    }

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) MARKERS.values().removeIf(p ->
                p instanceof D4CParticle marker && marker.markerLevel() == event.getLevel());
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        heldEye = null;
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
