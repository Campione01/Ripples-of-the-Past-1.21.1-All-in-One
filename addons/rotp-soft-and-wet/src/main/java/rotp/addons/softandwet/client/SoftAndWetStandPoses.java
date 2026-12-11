package rotp.addons.softandwet.client;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Shooting mode's stance (DESIGN.md 5.3 shooting_aim): while its user is in shooting mode and the Stand does nothing
 * else, Soft and Wet holds the stance, right hand along the look, left hand guarding the chest; how it moves into and
 * out of it is {@link StandStanceTrack}'s. The clips come from the add-on's own file
 * (assets/rotp_sw/animations/soft_and_wet_shooting.animation.json), drawn on the rig every skin shares. Every client that
 * sees the user knows the mode: the user's own client from ShootingState, the others from ShootingPose.
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SoftAndWetStandPoses {
    static final ResourceLocation CLIPS = SoftAndWetAddon.id("soft_and_wet_shooting");
    static final String AIM_CLIP = "shooting_aim";
    static final String INTO_CLIP = "shooting_mode_on";
    static final String OFF_CLIP = "shooting_mode_off";
    /** shooting_aim is a 2-second loop. */
    static final float AIM_TICKS = 40F;
    private static final Map<StandEntity, StandStanceTrack> TRACKS = new WeakHashMap<>();

    private SoftAndWetStandPoses() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        AddonStandAnimations.register(SoftAndWetAddon.id("shooting_stance"), SoftAndWetStandPoses::resolve);
    }

    @Nullable
    static StandAnimationState resolve(StandEntity stand, float partialTick) {
        if (stand.getType() != SoftAndWetAddon.SOFT_AND_WET_ENTITY.get()) {
            return null;
        }
        LivingEntity user = stand.getUser();
        EntityActionInstance action = LivingComponentAction.getCurEntityAction(stand);
        String move = action != null && action.ability instanceof Ability ability
                ? SoftAndWetClientInput.softAndWetMove(ability) : null;
        StandStanceTrack.Shown shown = TRACKS.computeIfAbsent(stand, key -> new StandStanceTrack())
                .next(user != null && Shooting.isOn(user), action, move, stand.tickCount);
        return switch (shown.clip()) {
            case NONE -> null;
            case AIM -> new StandAnimationState(CLIPS, AIM_CLIP, (stand.tickCount + partialTick) % AIM_TICKS);
            case INTO -> new StandAnimationState(CLIPS, INTO_CLIP, shown.since() + partialTick);
            case OFF -> new StandAnimationState(CLIPS, OFF_CLIP, shown.since() + partialTick);
        };
    }
}
