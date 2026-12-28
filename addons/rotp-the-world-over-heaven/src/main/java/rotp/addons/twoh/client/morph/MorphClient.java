package rotp.addons.twoh.client.morph;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.sounds.MorphSounds;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.render.PlayerFormRenderer;

/**
 * The morph's client (ADDENDUM-61 M6): the synced forms read for the voices and the local player's movement, the
 * abilities' own visuals ticked and drawn, everything dropped on leaving the server.
 */
public final class MorphClient {
    private MorphClient() {}

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            MorphSounds.installClient(MorphClientState::type);
            event.enqueueWork(() -> PlayerFormRenderer.registerStyle(ConversionMorphs.SOURCE, body -> {}, MorphDragonPose::follow));
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null && !Minecraft.getInstance().isPaused()) {
                MorphAbilityFx.tick(level);
            }
        }

        @SubscribeEvent
        public static void playerTick(PlayerTickEvent.Post event) {
            if (event.getEntity() instanceof LocalPlayer player) {
                MorphClientMovement.tick(player);
            }
        }

        @SubscribeEvent
        public static void stage(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            PoseStack poseStack = event.getPoseStack() == null ? new PoseStack() : event.getPoseStack();
            MorphAbilityFx.render(poseStack, event.getCamera(), event.getPartialTick().getGameTimeDeltaPartialTick(false),
                    Minecraft.getInstance().renderBuffers().bufferSource());
        }

        @SubscribeEvent
        public static void leave(EntityLeaveLevelEvent event) {
            if (event.getLevel().isClientSide()) {
                MorphClientState.forget(event.getEntity());
                MorphAbilityFx.forget(event.getEntity());
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            MorphClientState.clear();
            MorphAbilityFx.clear();
        }
    }
}
