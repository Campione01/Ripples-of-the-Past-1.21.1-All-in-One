package rotp.addons.softandwet.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.client.film.FilmBubbles;
import rotp.addons.softandwet.client.film.FilmPass;
import rotp.core.client.ClientGlobals;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The water bubble shield (DESIGN.md 2.6): while a Soft and Wet Stand performs the move, a sheet of water closes round
 * its user as a bubble, wobbling, tinted like water, fading in and out over the move. Drawn right after the user in the
 * entity pass (so a shader pack treats it as it treats the bubbles) from the Stand's own synced action, so every client
 * that sees Stands sees it; the projectiles it catches show as item bubbles. A user seen from their own eyes is not
 * drawn, and neither is the classic shield round them. While the realistic films run (FilmPass) it is a rippling sheet
 * of water round the body instead (FilmBubbles), bending and tinting what is behind it, and its user sees it from inside.
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT)
public final class WaterShieldFx {
    private static final int WATER = 0x6FA8F0;

    private WaterShieldFx() {}

    @SubscribeEvent
    public static void afterUser(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity user = event.getEntity();
        if (!ClientGlobals.canSeeStands || !SoftAndWetAddon.hasSoftAndWet(user)) {
            return;
        }
        StandPower power = StandPower.get(user);
        if (!(power != null && power.getSummonedStandEntity() instanceof StandEntity stand)) {
            return;
        }
        float fade = shieldFade(stand);
        if (fade <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float partialTick = event.getPartialTick();
        Vec3 centre = user.getPosition(partialTick).add(0, user.getBbHeight() / 2, 0);
        float size = shieldSize(user);
        if (FilmPass.active()) {
            FilmBubbles.waterShield(user, centre, size * 0.98F, fade, event.getPackedLight());
            return;
        }
        float t = user.tickCount + partialTick;
        float wobble = 1F + 0.03F * Mth.sin(t * 0.6F);
        int alpha = (int) (fade * 255);
        int light = event.getPackedLight();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        pose.pushPose();
        pose.translate(0, user.getBbHeight() / 2, 0);
        pose.pushPose();
        SwSprites.faceCamera(pose, mc.getEntityRenderDispatcher(), centre, size * 0.42F);
        pose.scale(wobble, 2F - wobble, 1F);
        SwSprites.quad(pose, SwTranslucent.buffer(buffers, RenderType.entityTranslucent(SwSprites.ENCASEMENT)),
                size / 2, size / 2, 0.5F, 0, 1F, 1F, alpha << 24 | WATER, light);
        pose.popPose();
        pose.pushPose();
        SwSprites.faceCamera(pose, mc.getEntityRenderDispatcher(), centre, size * 0.42F + SwSprites.LAYER_STEP * 2);
        pose.scale(wobble, 2F - wobble, 1F);
        SwSprites.quad(pose, SwTranslucent.buffer(buffers, RenderType.entityTranslucent(SwSprites.ENCASEMENT)),
                size / 2, size / 2, 0, 0, 0.5F, 1F, alpha << 24 | 0xFFFFFF, SwSprites.rimLight(light));
        pose.popPose();
        pose.popPose();
    }

    /**
     * A user seen from their own eyes is not drawn, so the event above never comes for them; with the realistic films
     * their own shield is still queued (after the entities, before the opaque depth is copied) and seen from inside, as
     * the film's faint veil with the water's tint towards the screen's edges.
     */
    @SubscribeEvent
    public static void ownShield(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !FilmPass.active()
                || event.getCamera().isDetached() || !(event.getCamera().getEntity() instanceof LivingEntity user)
                || !ClientGlobals.canSeeStands || !SoftAndWetAddon.hasSoftAndWet(user)) {
            return;
        }
        StandPower power = StandPower.get(user);
        if (!(power != null && power.getSummonedStandEntity() instanceof StandEntity stand)) {
            return;
        }
        float fade = shieldFade(stand);
        if (fade <= 0) {
            return;
        }
        float partialTick = ClientUtil.partialTick(user);
        Vec3 centre = user.getPosition(partialTick).add(0, user.getBbHeight() / 2, 0);
        int light = Minecraft.getInstance().getEntityRenderDispatcher().getPackedLightCoords(user, partialTick);
        FilmBubbles.waterShield(user, centre, shieldSize(user) * 0.98F, fade, light);
    }

    private static float shieldSize(LivingEntity user) {
        return (Math.max(user.getBbWidth() * 1.4F, user.getBbHeight()) + 0.7F) / 0.98F;
    }

    /** 0..1 while the Stand performs the water shield: fading in over 4 ticks, out over the last 6. */
    static float shieldFade(StandEntity stand) {
        EntityActionInstance action = LivingComponentAction.getCurEntityAction(stand);
        if (action == null || action.getPhase() != ActionPhase.PERFORM || !(action.ability instanceof Ability ability)
                || !"water_shield".equals(SoftAndWetClientInput.softAndWetMove(ability))) {
            return 0;
        }
        float in = Math.min(1F, action.getPhaseTick() / 4F);
        float out = Math.min(1F, action.getPhaseTicksLeft() / 6F);
        return Math.max(0F, Math.min(in, out));
    }
}
