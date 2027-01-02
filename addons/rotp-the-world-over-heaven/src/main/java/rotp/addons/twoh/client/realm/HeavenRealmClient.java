package rotp.addons.twoh.client.realm;

import java.io.IOException;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionTransitionScreenEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.client.cosmos.CosmosCompositeHooks;
import rotp.core.client.cosmos.CosmosPackRoute;

/**
 * Wires the realm's effects into the client (REALM-FX.md 7): the dimension effects, the paint program, the sky registry
 * entry, the pre-composite hook, the transition screens, the white-out layer, and the per-frame and per-tick work. The
 * backend's realm_fx messages reach {@link HeavenRealmState}'s public entry points through the add-on's client hooks.
 */
public final class HeavenRealmClient {
    /** Under King Crimson's erase (HIGHEST), Gold Experience Requiem's return (HIGHEST - 1) and Made in Heaven (HIGHEST - 2). */
    static final int SKY_PRIORITY = ClientSkyRenderers.HIGHEST_PRIORITY - 10;
    private static final float FOG_PUSHED = 2048.0F;

    private HeavenRealmClient() {}

    // FML hands each method to the mod bus by its event type (IModBusEvent): every event here is one.
    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            ClientSkyRenderers.register(HeavenRealm.id("realm_sky"), SKY_PRIORITY, HeavenSkyRenderer::provide);
            CosmosCompositeHooks.register(HeavenRealm.id("realm_void_depth"), HeavenRealmShell::beforeComposites);
        }

        @SubscribeEvent
        public static void dimensionEffects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(HeavenRealm.EFFECTS, new HeavenRealmEffects());
        }

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), HeavenRealm.id("heaven_paint"),
                    DefaultVertexFormat.POSITION), HeavenRealmPaint::setProgram);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), HeavenRealm.id("heaven_mist"),
                    DefaultVertexFormat.POSITION), HeavenMist::setProgram);
        }

        @SubscribeEvent
        public static void guiLayers(RegisterGuiLayersEvent event) {
            event.registerAboveAll(HeavenRealm.id("realm_whiteout"), HeavenWhiteout.INSTANCE);
        }

        /** Heaven's own screens; none for a seamless transfer the server announced (ADDENDUM-63). */
        @SubscribeEvent
        public static void transitionScreens(RegisterDimensionTransitionScreenEvent event) {
            event.registerIncomingEffect(HeavenRealm.DIMENSION, HeavenSeamlessClient::incoming);
            event.registerOutgoingEffect(HeavenRealm.DIMENSION, HeavenSeamlessClient::outgoing);
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private static final Logger LOGGER = LogUtils.getLogger();
        private static long realmTicks;
        private static int unreachedFrames;

        private GameEvents() {}

        @SubscribeEvent
        public static void frameStart(RenderFrameEvent.Pre event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            boolean shaders = HeavenRealmRoute.current() != CosmosPackRoute.NO_SHADERS;
            // the held picture of a seamless transfer counts as a screen: the realm's first-frame cues wait for its reveal
            HeavenRealmState.beginFrame(level, mc.screen != null || HeavenSeamlessClient.holdsPicture(), shaders);
            HeavenRealmShell.beginFrame();
            HeavenSkyRenderer.beginFrame();
            HeavenMist.beginFrame(level != null && HeavenRealm.isRealm(level), shaders);
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
            HeavenRealmEffects.setLightBoost(level == null ? 0.0F : HeavenRealmState.frame(level, camera, partial).lightBoost());
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.isPaused()) {
                return;
            }
            boolean realm = HeavenRealm.isRealm(level);
            realmTicks = realm ? realmTicks + 1 : 0;
            Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
            if (realm) {
                HeavenFloorMarks.tick(level, camera);
            }
            HeavenRealmState.Frame frame = HeavenRealmState.frame(level, camera, 0.0F);
            HeavenMotes.tick(realm, camera, frame.gather(), frame.domeCenter());
            HeavenCastFx.tick(level);
            HeavenCopyFx.tick(level);
        }

        @SubscribeEvent
        public static void stage(RenderLevelStageEvent event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            RenderLevelStageEvent.Stage stage = event.getStage();
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            boolean realm = HeavenRealm.isRealm(level);
            if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
                HeavenCastFx.queueAura(level, partial);
            } else if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
                if (realm && HeavenRealmRoute.current() != CosmosPackRoute.NO_SHADERS) {
                    if (!HeavenSkyRenderer.reachedThisFrame()) {
                        // a pack may skip the sky pass: ask the registry once more, in its own priority order
                        ClientSkyRenderers.suppressesClouds(level);
                    }
                    if (HeavenSkyRenderer.reachedThisFrame()) {
                        unreachedFrames = 0;
                        HeavenRealmShell.draw();
                    } else if (++unreachedFrames == 200) {
                        LOGGER.info("Heaven realm: a stronger sky effect has held the sky for 200 frames under the shader "
                                + "pack; no shell drawn");
                    }
                }
            } else if (WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) {
                Vec3 camera = event.getCamera().getPosition();
                PoseStack.Pose pose = event.getPoseStack() == null ? new PoseStack().last() : event.getPoseStack().last();
                MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
                HeavenCastFx.render(level, buffers, pose, camera, partial);
                HeavenBlinkFx.render(buffers, pose, camera);
                HeavenMotes.render(buffers, pose, camera, partial);
                if (realm && !RealFx.draws(RealFx.Item.REALM_COPY)) {
                    HeavenCopyFx.render(FxDraw.Ctx.of(buffers, pose, event.getCamera()), level, partial);
                    buffers.endBatch(FxDraw.translucentType(FxDraw.SOLID));
                    buffers.endBatch(net.minecraft.client.renderer.RenderType.eyes(FxDraw.SOLID));
                }
            } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                boolean pack = HeavenRealmRoute.current() != CosmosPackRoute.NO_SHADERS;
                HeavenRealmPaint.Mask mask = HeavenRealmPaint.Mask.NONE;
                if (realm && HeavenRealmShell.drawn()) {
                    mask = HeavenRealmShell.mask();
                    if (mask.texture() != 0) {
                        HeavenRealmPaint.draw(level, event.getModelViewMatrix(), event.getProjectionMatrix(),
                                event.getCamera().getPosition(), partial, mask);
                    }
                }
                if (realm) {
                    HeavenMist.draw(level, event.getModelViewMatrix(), event.getProjectionMatrix(),
                            event.getCamera().getPosition(), partial, mask, pack);
                    // the reality copy's ground under the floor seen through the glass
                    if (HeavenCopyFx.active()) {
                        HeavenRealmPaint.drawGlass(level, event.getModelViewMatrix(), event.getProjectionMatrix(),
                                event.getCamera().getPosition(), partial, HeavenMist.depthThisFrame());
                    }
                }
            }
        }

        /** The block outline would float as a black frame on the star ocean. */
        @SubscribeEvent
        public static void highlight(RenderHighlightEvent.Block event) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null && HeavenRealm.isRealm(level) && HeavenRealm.FLOOR_BLOCK.equals(
                    BuiltInRegistries.BLOCK.getKey(level.getBlockState(event.getTarget().getBlockPos()).getBlock()))) {
                event.setCanceled(true);
            }
        }

        /** No fog in the realm: far people keep their own colours instead of fading to a flat tone over the stars. */
        @SubscribeEvent
        public static void fog(ViewportEvent.RenderFog event) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null && HeavenRealm.isRealm(level)) {
                event.setNearPlaneDistance(FOG_PUSHED);
                event.setFarPlaneDistance(FOG_PUSHED * 2.0F);
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void join(EntityJoinLevelEvent event) {
            if (!(event.getLevel() instanceof ClientLevel level) || !HeavenRealm.isRealm(level)) {
                return;
            }
            HeavenFloorMarks.onJoin(level, event.getEntity());
            Minecraft mc = Minecraft.getInstance();
            // the first two seconds are this client's own arrival, when everyone already there comes into tracking
            if (event.getEntity() != mc.player && realmTicks > 40) {
                HeavenCastFx.arrival(level, event.getEntity(), mc.gameRenderer.getMainCamera().getPosition());
            }
        }

        @SubscribeEvent
        public static void standTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
            if (event.getEntity() instanceof rotp.core.powersystem.standpower.entity.StandEntity stand
                    && stand.level().isClientSide()) {
                HeavenBlinkHold.afterTick(stand);
            }
        }

        /**
         * The client's level is replaced: what was drawn from its entities and blocks goes with it (the realm's state
         * itself notices the change at the next frame, and its return reveal still needs the session).
         */
        @SubscribeEvent
        public static void levelUnload(LevelEvent.Unload event) {
            if (event.getLevel() instanceof ClientLevel) {
                HeavenFloorMarks.clear();
                HeavenMotes.clear();
                HeavenBlinkFx.clear();
                HeavenBlinkHold.clear();
                HeavenCopyFx.clear();
                HeavenRealmPaint.releasePicture();
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            HeavenRealmState.reset();
            HeavenFloorMarks.clear();
            HeavenMotes.clear();
            HeavenBlinkFx.clear();
            HeavenBlinkHold.clear();
            HeavenCastFx.clear();
            HeavenCopyFx.clear();
            HeavenRealmShell.close();
            HeavenRealmPaint.close();
            HeavenMist.close();
        }
    }
}
