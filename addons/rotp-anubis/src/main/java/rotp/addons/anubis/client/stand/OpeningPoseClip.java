package rotp.addons.anubis.client.stand;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.stand.LoanSetup;
import rotp.addons.anubis.stand.OpeningPose;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The pose of {@link OpeningPose} as one sees it: a clip in the file of that Stand's own clips with the sword. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class OpeningPoseClip {
    private static final String CLIP = "anubis_two_blades";
    private static final String WITHOUT_ARMOR = "anubis_no_armor_two_blades";
    /** In which of its own ticks each Stand was first seen in the pose. Its ticks stand still in stopped time, and so does it. */
    private static final Map<StandEntity, Integer> SINCE_TICK = new WeakHashMap<>();

    private OpeningPoseClip() {}

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        AddonStandAnimations.register(AnubisAddon.id("opening_pose"), OpeningPoseClip::of);
    }

    @Nullable
    private static StandAnimationState of(StandEntity stand, float partialTick) {
        if (!OpeningPose.isStruckBy(stand)) {
            SINCE_TICK.remove(stand);
            return null;
        }
        float ticks = stand.tickCount - SINCE_TICK.computeIfAbsent(stand, seen -> seen.tickCount) + partialTick;
        // Whatever it does ends the pose; the server's word for that comes a little later.
        if (ticks >= OpeningPose.LASTS_TICKS || stand.getCurStandAction() != null) {
            return null;
        }
        ResourceLocation type = stand.getStandType();
        ResourceLocation file = LoanSetup.CLIPS.withSuffix("/" + type.getNamespace() + "/" + type.getPath());
        AnimationSet clips = AnimationLoader.getInstance().getAnimSet(file);
        // Asked first: the core writes into the log what it does not find.
        String clip = clips == null ? null : !stand.isSilverChariotArmorVisible() && has(clips, WITHOUT_ARMOR) ? WITHOUT_ARMOR
                : has(clips, CLIP) ? CLIP : null;
        return clip == null ? null : new StandAnimationState(file, clip, ticks);
    }

    private static boolean has(AnimationSet clips, String clip) {
        return clips.getOwnNamedAnim(ActionAnimIdentifier.getOrCreate(clip, false), false) != null;
    }
}
