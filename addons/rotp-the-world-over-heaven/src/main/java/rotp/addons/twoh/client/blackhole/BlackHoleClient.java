package rotp.addons.twoh.client.blackhole;

import java.io.IOException;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.blackhole.BlackHoleEntity;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import rotp.core.client.cosmos.CosmosCompositeHooks;

/**
 * Wires the black hole's effects into the client (BLACKHOLE-FX.md 11): its four programs, a renderer that draws nothing
 * for the hole entity (the pass draws it), the pre-composite hook for depth copy B under a pack, the Stand's palms from
 * the core's living layer pass, and the per-frame and per-tick work. The backend's black_hole_fx phases reach
 * {@link BlackHoleState}'s public entry points through the add-on's client hooks.
 */
public final class BlackHoleClient {
    static final ResourceLocation HOLE_ENTITY = TheWorldOverHeavenAddon.id("black_hole");

    private BlackHoleClient() {}

    // FML hands each method to the mod bus by its event type (IModBusEvent): every event here is one.
    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private static final Logger LOGGER = LogUtils.getLogger();

        private ModEvents() {}

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            CosmosCompositeHooks.register(TheWorldOverHeavenAddon.id("black_hole_depth"), BlackHolePass::beforeComposites);
            event.enqueueWork(() -> LivingEntityRenderLayerExtensions.register(TheWorldOverHeavenAddon.id("black_hole_palms"),
                    900, BlackHoleCast::layer));
        }

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), TheWorldOverHeavenAddon.id("black_hole_copy"),
                    DefaultVertexFormat.POSITION), BlackHolePass::setCopy);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), TheWorldOverHeavenAddon.id("black_hole_fx"),
                    DefaultVertexFormat.POSITION), BlackHolePass::setFx);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), TheWorldOverHeavenAddon.id("black_hole_bloom"),
                    DefaultVertexFormat.POSITION), BlackHolePass::setBloom);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    TheWorldOverHeavenAddon.id("black_hole_composite"), DefaultVertexFormat.POSITION),
                    BlackHolePass::setComposite);
        }

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            if (BuiltInRegistries.ENTITY_TYPE.containsKey(HOLE_ENTITY)) {
                noop(event, BuiltInRegistries.ENTITY_TYPE.get(HOLE_ENTITY));
            } else {
                LOGGER.info("Black hole: no entity type {} is registered yet; no renderer bound", HOLE_ENTITY);
            }
        }

        private static <T extends Entity> void noop(EntityRenderersEvent.RegisterRenderers event, EntityType<T> type) {
            event.registerEntityRenderer(type, NoopRenderer::new);
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void frameStart(RenderFrameEvent.Pre event) {
            BlackHoleCast.beginFrame();
            BlackHolePass.beginFrame();
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.isPaused()) {
                return;
            }
            BlackHoleState.tick(level);
            BlackHoleDebrisClient.tick();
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
            if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
                BlackHoleCast.setInLevel(true);
            } else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                // the torn-up blocks are opaque world: drawn before the lens copies its depth, with Iris's batching source too
                BlackHoleDebrisClient.render(level, WorldRenderBuffers.ordered(mc.renderBuffers().bufferSource()),
                        event.getPoseStack(), event.getCamera(), partial);
                BlackHolePass.afterOpaque();
            }
            if (BlackHoleState.any() && WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) {
                PoseStack.Pose pose = event.getPoseStack() == null ? new PoseStack().last() : event.getPoseStack().last();
                BlackHoleInfall.render(level, mc.renderBuffers().bufferSource(), pose, event.getCamera(), partial);
            }
        }

        /** After the frame, last of all (LOWEST): the realm's paint and the realistic canon FX are in the frame it bends. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void afterLevel(RenderLevelStageEvent event) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL
                    || ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            BlackHoleCast.setInLevel(false);
            BlackHolePass.afterLevel(level, event.getCamera(), event.getModelViewMatrix(), event.getProjectionMatrix(),
                    event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }

        /** A hole entity this client begins to track: a late arrival gets no OPEN, so its record comes from the entity. */
        @SubscribeEvent
        public static void join(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide() && event.getEntity() instanceof BlackHoleEntity) {
                BlackHoleState.tracked(event.getEntity().getId());
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            BlackHoleState.reset();
            BlackHoleDebrisClient.reset();
            BlackHolePass.close();
        }

        @SubscribeEvent
        public static void levelUnload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                BlackHoleState.reset();
                BlackHoleDebrisClient.reset();
            }
        }
    }
}
