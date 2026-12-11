package rotp.addons.twoh.client.canonfx.fog.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohErosion;

/**
 * Wires the screen dark fog (ADDENDUM-54 section 3) into the client: its GUI layer right under vanilla's camera
 * overlays (the Haze film, registered below all, stays under it: the dark fog covers the film), its weights each tick,
 * the fog's marker effect kept out of the HUD and the inventory, and a fresh start at logout.
 */
public final class DarkFogScreenClient {
    public static final ResourceLocation LAYER = TheWorldOverHeavenAddon.id("dark_fog_screen");

    private DarkFogScreenClient() {}

    // FML hands each method to the mod bus by its event type (IModBusEvent).
    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void guiLayers(RegisterGuiLayersEvent event) {
            event.registerBelow(VanillaGuiLayers.CAMERA_OVERLAYS, LAYER, DarkFogLayer.INSTANCE);
        }

        @SubscribeEvent
        public static void extensions(RegisterClientExtensionsEvent event) {
            event.registerMobEffect(HiddenMarker.INSTANCE, TwohErosion.IN_DARK_FOG);
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.player == null || mc.isPaused()) {
                return;
            }
            DarkFogLayer.tick(mc.player, level);
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            DarkFogLayer.reset();
        }
    }
}
