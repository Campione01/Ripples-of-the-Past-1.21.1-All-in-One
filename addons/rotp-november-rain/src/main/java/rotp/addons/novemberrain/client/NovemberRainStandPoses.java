package rotp.addons.novemberrain.client;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * November Rain away from Jodio's head: it walks on its four legs while it is steered across the ground, holds a stance
 * in the air, and glides back when it is recalled. NovemberRainMoveTrack picks the clip and its time; the clips are the
 * add-on's own (assets/rotp_november_rain/animations/november_rain_moves.animation.json, written by
 * migration/november-rain-move-clips.py). Every client sees the same: the Stand's synced flags say where it is, and its
 * position over the last tick how fast it walks.
 */
@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID, value = Dist.CLIENT)
public final class NovemberRainStandPoses {
    static final ResourceLocation CLIPS = NovemberRainAddon.id("november_rain_moves");
    private static final Map<StandEntity, NovemberRainMoveTrack> TRACKS = new WeakHashMap<>();

    private NovemberRainStandPoses() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        // without the core's add-on Stand poses the Stand keeps its own idle away from the head, as before
        if (RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ADDON_STAND_ANIMATIONS_V1)) {
            AddonStandAnimations.register(NovemberRainAddon.id("moves"), NovemberRainStandPoses::resolve);
        }
    }

    @Nullable
    static StandAnimationState resolve(StandEntity stand, float partialTick) {
        if (!(stand instanceof NovemberRainStandEntity rain)) {
            return null;
        }
        boolean acting = LivingComponentAction.getCurEntityAction(stand) != null || stand.isArmsOnlyMode();
        NovemberRainMoveTrack.Shown shown = TRACKS.computeIfAbsent(stand, key -> new NovemberRainMoveTrack())
                .next(mode(rain), acting, speedRatio(stand), stand.tickCount - stand.nonIdlePoseTimeStamp, stand.tickCount);
        String clip = shown.clipName();
        return clip == null ? null : new StandAnimationState(CLIPS, clip, shown.ticksAt(partialTick));
    }

    private static NovemberRainMoveTrack.Mode mode(NovemberRainStandEntity rain) {
        if (rain.isBeingRetracted()) {
            return NovemberRainMoveTrack.Mode.RETURN;
        }
        boolean steered = rain.isManuallyControlled();
        if (!steered && rain.followingUserIsEnabled()) {
            return NovemberRainMoveTrack.Mode.NONE;
        }
        // the entity's own test for walking (its tick() drops the Stand to the ground by it)
        return steered && rain.walksUnderManualControl()
                ? NovemberRainMoveTrack.Mode.GROUND : NovemberRainMoveTrack.Mode.AIR;
    }

    /** The last tick's ground speed over STRIDE, negative when the Stand backed away from where its body faces. */
    private static double speedRatio(StandEntity stand) {
        double dx = stand.getX() - stand.xo;
        double dz = stand.getZ() - stand.zo;
        double speed = Math.sqrt(dx * dx + dz * dz);
        double yaw = Math.toRadians(stand.yBodyRot);
        double forward = -Math.sin(yaw) * dx + Math.cos(yaw) * dz;
        return (forward < -0.5D * speed ? -speed : speed) / NovemberRainStandEntity.STRIDE;
    }
}
