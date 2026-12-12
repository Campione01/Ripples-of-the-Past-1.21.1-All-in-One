package rotp.addons.twoh.client.env;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.realm.HeavenRealm;
import rotp.addons.twoh.client.realm.HeavenRealmState;
import rotp.core.api.client.render.ClientRenderCompatibility;

/**
 * Wires the environment rules' client picture (ADDENDUM-52 section 3): the rules and the camera's switch each tick, the
 * frame's partial tick for the hooks, the classic curtain and motes after the particles (the realistic version draws its
 * own instead), and everything forgotten at logout and at a change of dimension.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class EnvClientEvents {
    private EnvClientEvents() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) {
            return;
        }
        EnvClient.tick(mc, level);
    }

    /** The hooks' partial tick, and in the realm this frame's veil and light lift (before the light map is made). */
    @SubscribeEvent
    public static void frameStart(RenderFrameEvent.Pre event) {
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        EnvClient.beginFrame(partial);
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        EnvHeaven.setNight(nightAmount(mc, level, partial));
        if (level == null || !EnvClient.on() || !HeavenRealm.isRealm(level)) {
            EnvHeaven.setFrame(null);
            return;
        }
        EnvHeaven.setFrame(EnvHeaven.veil(EnvClient.rain(level, partial), EnvClient.thunder(level, partial),
                level.getSkyFlashTime() > 0 ? 1.0F : 0.0F, EnvClient.dayTimeOfDay(level, partial),
                mc.gameRenderer.getMainCamera().getLookVector().x(), mc.options.getEffectiveRenderDistance(),
                level.getMoonPhase()));
    }

    /** The night lift in the Heaven's arena at the camera's local time (a time rule's, else the realm's own clock). */
    private static float nightAmount(Minecraft mc, ClientLevel level, float partial) {
        if (level == null || mc.player == null || !HeavenRealm.isRealm(level)) {
            return 0.0F;
        }
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        boolean inside = HeavenRealmState.insideArena(camera.x, camera.z);
        double dayTime = EnvClient.on() ? EnvClient.dayTimeOfDay(level, partial)
                : Math.floorMod(level.getDayTime(), 24000L);
        return EnvHeaven.nightAmount(inside, dayTime);
    }

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !EnvClient.on()
                || ClientRenderCompatibility.isIrisShadowPass() || RealFx.draws(RealFx.Item.ENV)) {
            return;
        }
        PoseStack.Pose pose = event.getPoseStack() == null ? new PoseStack().last() : event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        EnvClassicFx.render(FxDraw.Ctx.of(buffers, pose, event.getCamera()), level,
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
        for (RenderType type : EnvClassicFx.types()) {
            buffers.endBatch(type);
        }
    }

    @SubscribeEvent
    public static void clone(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level().dimension() != event.getNewPlayer().level().dimension()) {
            EnvClient.reset();
        }
    }

    /** The client's level is replaced: its tracked zones and blends belong to it. */
    @SubscribeEvent
    public static void levelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            EnvClient.reset();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        EnvClient.reset();
    }
}
