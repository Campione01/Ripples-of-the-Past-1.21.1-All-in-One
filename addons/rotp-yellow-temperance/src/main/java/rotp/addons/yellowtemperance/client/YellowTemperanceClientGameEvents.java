package rotp.addons.yellowtemperance.client;

import rotp.core.api.client.render.ScopedPlayerModelVisibility;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.disguise.DisguiseMode;
import rotp.addons.yellowtemperance.disguise.YellowTemperanceDisguiseState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(
        modid = YellowTemperanceAddon.MOD_ID,
        value = Dist.CLIENT)
public final class YellowTemperanceClientGameEvents {
    private YellowTemperanceClientGameEvents() {}

    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        if (!(event.getEntity()
                instanceof AbstractClientPlayer player)) {
            return;
        }
        YellowTemperanceDisguiseState disguise =
                YellowTemperanceDisguiseState.of(player);
        if (disguise.mode() == DisguiseMode.PLAYER
                && !disguise.playerName().isBlank()) {
            event.setContent(Component.literal(
                    disguise.playerName()));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void restoreShadow(RenderPlayerEvent.Pre event) {
        YellowTemperanceDisguiseLayer.restoreShadow(event.getRenderer());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hidePlayer(RenderPlayerEvent.Pre event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player)
                || YellowTemperanceVisuals.resolve(player, event.getPartialTick()) == null) {
            return;
        }
        DisguiseMode mode = YellowTemperanceDisguiseState.of(player).mode();
        if ((mode == DisguiseMode.ENTITY || mode == DisguiseMode.STAND_SELF)
                && YellowTemperanceDisguiseLayer.renderEntityDisguise(
                        player, event.getRenderer(), event.getPoseStack(), event.getMultiBufferSource(),
                        event.getPackedLight(), event.getPartialTick())) {
            event.setCanceled(true);
            return;
        }
        if (mode == DisguiseMode.PLAYER && YellowTemperanceDisguiseLayer.canRender(player, event.getPartialTick())) {
            ScopedPlayerModelVisibility.hideForCurrentRender(player, event.getRenderer().getModel());
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level) {
            YellowTemperanceDisguiseLayer.clearCache(level);
        }
    }

    @SubscribeEvent
    public static void onLogout(
            ClientPlayerNetworkEvent.LoggingOut event) {
        YellowTemperanceDisguiseLayer.clearCache();
    }
}
