package rotp.addons.khnum.client;

import rotp.core.api.client.render.ScopedPlayerModelVisibility;
import rotp.core.client.util.functions.ClientUtil;
import rotp.addons.khnum.KhnumAddon;
import rotp.addons.khnum.disguise.DisguiseMode;
import rotp.addons.khnum.disguise.KhnumDisguiseState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.util.TriState;

@EventBusSubscriber(
        modid = KhnumAddon.MOD_ID,
        value = Dist.CLIENT)
public final class KhnumClientGameEvents {
    private KhnumClientGameEvents() {}

    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        if (!(event.getEntity()
                instanceof AbstractClientPlayer player)) {
            return;
        }
        KhnumDisguiseState disguise = KhnumDisguiseState.of(player);
        if (disguise.mode() == DisguiseMode.PLAYER
                && !disguise.playerName().isBlank()) {
            event.setContent(Component.literal(
                    disguise.playerName()));
        }
        else if (disguise.mode() == DisguiseMode.ENTITY) {
            event.setCanRender(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void renderFirstPersonArm(
            RenderArmEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = ClientUtil.partialTick(event.getPlayer());
        int light = minecraft
                .getEntityRenderDispatcher()
                .getPackedLightCoords(
                        event.getPlayer(), partialTick);
        if (minecraft.getCameraEntity() == minecraft.player
                && KhnumDisguiseLayer.renderFirstPersonReplacement(
                event.getPlayer(),
                event.getArm(),
                event.getPoseStack(),
                event.getMultiBufferSource(),
                light,
                partialTick)) {
            event.setCanceled(true);
        }
    }

    // Restore a shared player renderer before a replacement render can cancel the event.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void syncPlayerShadow(RenderPlayerEvent.Pre event) {
        if (event.getEntity() instanceof AbstractClientPlayer player) {
            KhnumDisguiseLayer.syncShadow(event.getRenderer(), player, event.getPartialTick());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hidePlayer(RenderPlayerEvent.Pre event) {
        if (!(event.getEntity()
                instanceof AbstractClientPlayer player)) {
            return;
        }
        if (!KhnumDisguiseLayer.canRender(
                player, event.getPartialTick())) {
            return;
        }
        // As in the 1.16.5 original, a mob disguise replaces the whole player
        // render, so the player's armor and held-item layers are not drawn.
        if (KhnumDisguiseLayer.renderEntityReplacement(
                player,
                event.getPoseStack(),
                event.getMultiBufferSource(),
                event.getPackedLight(),
                event.getPartialTick())) {
            event.setCanceled(true);
            return;
        }
        ScopedPlayerModelVisibility.hideForCurrentRender(
                player, event.getRenderer().getModel());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void renderCreature(RenderLivingEvent.Pre<?, ?> event) {
        if (event.getEntity() instanceof Mob mob
                && KhnumDisguiseLayer.renderEntityReplacement(mob, event.getPoseStack(),
                        event.getMultiBufferSource(), event.getPackedLight(), event.getPartialTick())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        KhnumDisguiseLayer.tickGolemSwings();
    }

    @SubscribeEvent
    public static void onLogout(
            ClientPlayerNetworkEvent.LoggingOut event) {
        KhnumDisguiseLayer.clearCache();
    }
}
