package rotp.addons.twoh.client.canonfx;

import java.io.IOException;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.armament.ArmamentFx;
import rotp.addons.twoh.client.canonfx.armament.ArmamentTrails;
import rotp.addons.twoh.client.canonfx.bolt.TwohBoltRenderer;
import rotp.addons.twoh.client.canonfx.bolt.TwohBolts;
import rotp.addons.twoh.client.canonfx.fog.DarkFog;
import rotp.addons.twoh.client.canonfx.fog.ErodedVapourParticle;
import rotp.addons.twoh.client.canonfx.fog.ErosionWisp;
import rotp.addons.twoh.client.canonfx.haze.HazeLayer;
import rotp.addons.twoh.client.canonfx.hit.TrueHitFx;
import rotp.addons.twoh.client.canonfx.infuse.InfuseFx;
import rotp.addons.twoh.client.canonfx.blink.StandBlinkFx;
import rotp.addons.twoh.client.canonfx.overwrite.pixel.BodyOutlines;
import rotp.addons.twoh.client.canonfx.overwrite.pixel.PixelFx;
import rotp.addons.twoh.client.canonfx.overwrite.pixel.PixelHeldStar;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.refvideo.MarkCrackFx;
import rotp.addons.twoh.client.canonfx.refvideo.RefAuraFx;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirlPass;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirls;
import rotp.addons.twoh.client.canonfx.rift.RiftFx;
import rotp.addons.twoh.client.canonfx.rift.RiftPass;
import rotp.addons.twoh.client.canonfx.wind.WhirlwindFx;
import rotp.addons.twoh.client.canonfx.wind.WindPressureFx;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteClassicLight;
import rotp.addons.twoh.client.timefield.TimeFieldPackPass;
import rotp.addons.twoh.fx.TwohFxParticles;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.client.cosmos.CosmosCompositeHooks;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Wires the canon FX into the client (CANON-FX.md): the message particles' providers, the eroded vapour, the rift program,
 * the Haze film under every HUD element, the bolt renderer (once the backend's type exists), the pre-composite hooks, the
 * realistic version's programs (rebuilt at each resource reload) and steps (CANON-FX.md 12), and the per-frame and
 * per-tick work. An effect the realistic version draws is not drawn the classic way. Every effect's state is dropped at
 * logout and at a change of dimension. The realistic pass after the frame runs at LOW priority: after the realm's
 * final paint (NORMAL), before the black hole (LOWEST), which bends it.
 */
public final class CanonFxClient {
    public static final net.minecraft.resources.ResourceLocation BOLT_TYPE = TheWorldOverHeavenAddon.id("twoh_bolt");

    private CanonFxClient() {}

    // FML hands each method to the mod bus by its event type (IModBusEvent): every event here is one.
    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            CosmosCompositeHooks.register(TheWorldOverHeavenAddon.id("rift_depth"), RiftPass::beforeComposites);
            CosmosCompositeHooks.register(TheWorldOverHeavenAddon.id("realfx_depth"), RealFx::beforeComposites);
            CosmosCompositeHooks.register(TheWorldOverHeavenAddon.id("reftwirl_depth"), RefTwirlPass::beforeComposites);
            StandBlinkFx.register();
            ArmamentTrails.register();
            RefAuraFx.armedBy(id -> {
                ClientLevel level = Minecraft.getInstance().level;
                return level != null && ArmamentFx.armed(id, level.getGameTime());
            });
        }

        @SubscribeEvent
        public static void particles(RegisterParticleProvidersEvent event) {
            event.registerSpecial(TwohFxParticles.WHIRLWIND, (o, level, x, y, z, a, b, c) -> {
                WhirlwindFx.start(level, x, y, z, o);
                return null;
            });
            event.registerSpecial(TwohFxParticles.WIND_PRESSURE, (o, level, x, y, z, a, b, c) -> {
                WindPressureFx.wave(level, x, y, z, o);
                return null;
            });
            event.registerSpecial(TwohFxParticles.DARK_FOG, (o, level, x, y, z, a, b, c) -> {
                DarkFog.field(level, x, y, z, o);
                return null;
            });
            event.registerSpecial(TwohFxParticles.EROSION_WISP, (o, level, x, y, z, a, b, c) -> {
                ErosionWisp.start(level, x, y, z, o);
                return null;
            });
            event.registerSpecial(TwohFxParticles.INFUSE_CRACKLE, (o, level, x, y, z, a, b, c) -> {
                InfuseFx.crackle(level, o.targetId());
                return null;
            });
            event.registerSpriteSet(TwohFxParticles.ERODED_VAPOUR, ErodedVapourParticle.Provider::new);
        }

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), TheWorldOverHeavenAddon.id("heaven_rift"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), RiftPass::setProgram);
        }

        @SubscribeEvent
        public static void reloads(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener(RealFx.RELOAD);
        }

        @SubscribeEvent
        public static void guiLayers(RegisterGuiLayersEvent event) {
            event.registerBelowAll(TheWorldOverHeavenAddon.id("haze_film"), HazeLayer.INSTANCE);
            event.registerBelowAll(TheWorldOverHeavenAddon.id("held_item_star"), PixelHeldStar.INSTANCE);
        }

        @SubscribeEvent
        @SuppressWarnings("unchecked")
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            BuiltInRegistries.ENTITY_TYPE.getOptional(BOLT_TYPE).ifPresent(type ->
                    event.registerEntityRenderer((EntityType<Entity>) type, TwohBoltRenderer::new));
        }

        @SubscribeEvent
        public static void layers(EntityRenderersEvent.AddLayers event) {
            BodyOutlines.addTo(event);
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private static final RenderType[] OURS = {RenderType.beaconBeam(FxDraw.SOLID, false), RenderType.eyes(FxDraw.SOLID)};

        private GameEvents() {}

        @SubscribeEvent
        public static void frameStart(RenderFrameEvent.Pre event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null) {
                return;
            }
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            TwohBolts.beginFrame(level, partial);
            TrueHitFx.beginFrame(FxClock.now(level, partial));
            ArmamentTrails.beginFrame(FxClock.now(level, partial));
            RiftFx.beginFrame(level, mc.gameRenderer.getMainCamera().getPosition(), FxClock.now(level, partial));
            RiftPass.beginFrame();
            RealFx.beginFrame();
            RefTwirlPass.beginFrame();
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.isPaused()) {
                return;
            }
            WhirlwindFx.tick(level);
            WindPressureFx.tick(level);
            DarkFog.tick(level);
            ErosionWisp.tick(level);
            InfuseFx.tick(level);
            RiftFx.tick(level);
            MarkCrackFx.tick(level);
            RefTwirls.tick(level);
            RealFx.tick(level);
            StoppedTime.tick(FxClock.ticks(level));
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
            float now = FxClock.now(level, partial);
            Vec3 camera = event.getCamera().getPosition();
            if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
                ArmamentFx.queueAuras(level, camera);
                ArmamentTrails.worldPass(true);
                if (!RealFx.enabled()) {
                    BodyOutlines.open();
                }
            } else if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
                ArmamentTrails.worldPass(false);
                RiftPass.packPass(camera, now);
                StandBlinkFx.renderGhosts(event.getPoseStack() == null ? new PoseStack() : event.getPoseStack(), camera, partial);
            } else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                RiftPass.vanilla(event.getModelViewMatrix(), event.getProjectionMatrix(), camera, now);
                PoseStack.Pose pose = event.getPoseStack() == null ? new PoseStack().last() : event.getPoseStack().last();
                FxDraw.Ctx ctx = FxDraw.Ctx.of(mc.renderBuffers().bufferSource(), pose, event.getCamera());
                if (RealFx.enabled()) {
                    RealFx.solids(ctx, level, partial);
                } else {
                    PixelFx.render(ctx, level, event.getCamera(), event.getModelViewMatrix(), event.getProjectionMatrix(), partial, now);
                }
                RealFx.afterOpaque(level, event.getCamera(), event.getModelViewMatrix(), event.getProjectionMatrix(), partial,
                        now);
            } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                RiftPass.overlay(event.getModelViewMatrix(), event.getProjectionMatrix(), camera, now);
            }
            if (WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) {
                PoseStack.Pose pose = event.getPoseStack() == null ? new PoseStack().last() : event.getPoseStack().last();
                MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
                FxDraw.Ctx ctx = FxDraw.Ctx.of(buffers, pose, event.getCamera());
                TwohBolts.renderVirtual(ctx);
                if (!RealFx.draws(RealFx.Item.WHIRLWIND)) WhirlwindFx.render(ctx, now);
                if (!RealFx.draws(RealFx.Item.WIND_PRESSURE)) WindPressureFx.render(ctx, now);
                if (!RealFx.draws(RealFx.Item.DARK_FOG)) DarkFog.render(ctx, now);
                if (!RealFx.draws(RealFx.Item.EROSION)) ErosionWisp.render(ctx, level, now, partial);
                if (!RealFx.draws(RealFx.Item.INFUSE)) InfuseFx.render(ctx, level, now, partial);
                if (!RealFx.draws(RealFx.Item.RIFT)) RiftFx.renderMotes(ctx, level, now);
                if (!RealFx.draws(RealFx.Item.TRUE_HIT)) TrueHitFx.render(ctx, now);
                if (!RealFx.draws(RealFx.Item.ARMAMENT)) ArmamentTrails.render(ctx);
                if (!RealFx.draws(RealFx.Item.MARK_CRACKS)) MarkCrackFx.render(ctx, level, now);
                if (!RealFx.enabled()) {
                    SelfOverwriteClassicLight.draw(ctx, level, event.getCamera(), event.getProjectionMatrix(), partial);
                }
                if (!RealFx.draws(RealFx.Item.REF_ERASE)) RefTwirls.render(ctx, level, now, partial);
                RealFx.world(ctx, level, now, partial);
                StandBlinkFx.renderSlits(ctx);
                for (RenderType type : OURS) {
                    buffers.endBatch(type);
                }
                // the translucent queue's batch of this context, and whatever shared batch is still open (the dark
                // fog's layers type is made per frame, so it is not named here)
                buffers.endBatch(ctx.glass());
                buffers.endLastBatch();
            }
        }

        /**
         * After the frame (the pack's final image), after the realm's paint and before the black hole; the time fields'
         * marks first, which lie on the ground these effects hang over.
         */
        @SubscribeEvent(priority = EventPriority.LOW)
        public static void afterLevel(RenderLevelStageEvent event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL
                    || ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            TimeFieldPackPass.afterLevel();
            RealFx.afterLevel(level, event.getCamera(), event.getModelViewMatrix(), event.getProjectionMatrix(), partial,
                    FxClock.now(level, partial));
            RefTwirlPass.afterLevel(level, event.getCamera(), event.getModelViewMatrix(), event.getProjectionMatrix(), partial,
                    FxClock.now(level, partial));
        }

        /** A dissolved body is not drawn: its dust is. */
        @SubscribeEvent
        public static void living(RenderLivingEvent.Pre<?, ?> event) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null && InfuseFx.hidden(event.getEntity().getId(), FxClock.ticks(level))) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void clone(ClientPlayerNetworkEvent.Clone event) {
            if (event.getOldPlayer().level().dimension() != event.getNewPlayer().level().dimension()) {
                clearWorld();
            }
        }

        /** The client's level is replaced (a dimension change, death's respawn elsewhere, logout): drop all it held. */
        @SubscribeEvent
        public static void levelUnload(LevelEvent.Unload event) {
            if (event.getLevel() instanceof ClientLevel level) {
                clearWorld();
                RefAuraFx.left(level);
            }
        }

        /** The Stands that can carry the aura. LOWEST: one that another mod keeps out does not come. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void standJoined(EntityJoinLevelEvent event) {
            if (event.getEntity() instanceof StandEntity stand && event.getLevel() == Minecraft.getInstance().level) {
                RefAuraFx.joined(stand);
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            clearWorld();
            RiftFx.clear();
            HazeLayer.reset();
            RiftPass.close();
            RealFx.close();
            PixelFx.close();
            RefTwirlPass.close();
            FxClock.reset();
        }

        private static void clearWorld() {
            TwohBolts.clear();
            WhirlwindFx.clear();
            WindPressureFx.clear();
            DarkFog.clear();
            ErosionWisp.clear();
            InfuseFx.clear();
            RiftFx.changedLevel();
            RealFx.clear();
            PixelFx.clear();
            StoppedTime.clear();
            StandBlinkFx.clear();
            MarkCrackFx.clear();
            RefTwirls.clear();
            TrueHitFx.clear();
            ArmamentFx.clear();
            ArmamentTrails.clear();
        }
    }
}
