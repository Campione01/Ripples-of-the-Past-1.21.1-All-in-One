package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.client.fx.ClipTime;
import rotp.addons.anubis.client.fx.Gesture;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.addons.anubis.stand.LoanSetup;
import rotp.addons.anubis.strike.MoveAction;
import rotp.addons.anubis.strike.MoveView;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Which of our clips a body plays that makes no stroke of its own now. The strokes of players come with the moves; a Stand has the
 * bones of a Stand, so the strokes it has of the sword and its parry are asked for here.
 */
final class BodyClips {
    private static final ResourceLocation ID = AnubisAddon.id("sword");
    private static final String OF_STAND = "stand_";
    private static final String PHASING_SLASH = "phasing_slash";
    /** With the number of the slash behind its arm. */
    private static final String SLASH = "slash";
    private static final String FLURRY = "flurry";
    /** With the number of the stroke it ends on behind its arm: a Stand goes from one clip into the next without a transition. */
    private static final String FLURRY_END = "flurry_end";
    private static final String REST = "rest";

    private BodyClips() {}

    /** On the client's setup. */
    static void register() {
        AddonPlayerAnimations.register(ID, BodyClips::ofPlayer);
        AddonStandAnimations.register(ID, BodyClips::ofStand);
    }

    @Nullable
    private static PlayerAnimationState ofPlayer(Player player, float partialTick) {
        Gesture gesture = Gesture.of(player, partialTick);
        if (gesture == null) {
            return null;
        }
        String clip = gesture.kind().clip();
        return new PlayerAnimationState(MoveAction.ANIMATION_SET,
                gesture.kind() == Gesture.Kind.CROSSED ? clip : withArm(clip, player, gesture.hand()), gesture.ticks());
    }

    @Nullable
    private static StandAnimationState ofStand(StandEntity stand, float partialTick) {
        MoveView move = MoveView.of(stand, partialTick);
        if (move != null) {
            if (move.act() == HolderAct.DRAW_SLASH) {
                move = new MoveView(HolderAct.PHASING, move.step(), move.hand(), move.phase(),
                        move.phaseTicks(), move.phaseLengthTicks(), move.flurryTicks(), move.shape());
            }
            return switch (move.act()) {
                case PHASING -> madeForStands(stand, withArm(PHASING_SLASH, stand, move.hand()), ClipTime.of(move));
                case SLASH -> madeForStands(stand, withArm(SLASH, stand, move.hand()) + (move.step() + 1), ClipTime.of(move));
                case FLURRY -> move.phase() == ActionPhase.PERFORM
                        ? madeForStands(stand, withArm(FLURRY, stand, move.hand()), ClipTime.ofStandInFlurry(move))
                        : madeForStands(stand, withArm(FLURRY_END, stand, move.hand()) + ClipTime.endedOnStroke(move), ClipTime.afterFlurry(move));
                default -> null;
            };
        }
        // On guard or in a blow it stays as it is. But in a fit the blade meets a blow also while the Stand does nothing.
        Gesture gesture = LivingComponentAction.getCurEntityAction(stand) == null ? Gesture.of(stand, partialTick) : null;
        return gesture == null ? null : madeForStands(stand, withArm(gesture.kind().clip(), stand, gesture.hand()), gesture.ticks());
    }

    /** Whether a clip of ours has this body now. */
    static boolean isPosed(StandEntity stand, float partialTick) {
        return ofStand(stand, partialTick) != null;
    }

    /**
     * For a Stand that rests otherwise with the sword than without: from where its own model has the sword arm at rest, at the beginning,
     * to where it hangs with the sword, at the end. Asked of its own file only.
     *
     * @return null for all others
     */
    @Nullable
    static RotpAnimDefinition restWithSword(StandEntity stand, InteractionHand hand) {
        AnimationSet clips = AnimationLoader.getInstance().getAnimSet(ownFile(stand));
        return clips == null ? null : clips.getOwnNamedAnim(ActionAnimIdentifier.getOrCreate(OF_STAND + withArm(REST, stand, hand), false), false);
    }

    /**
     * Each Stand holds a sword in its own way and rests in a stance of its own, so each of ours has a file of its own
     * ({@link LoanSetup#CLIPS}); one of somebody else's add-on takes what is made for all of them. Found out here, because the core writes
     * into the log whatever it does not find.
     *
     * @param clip without what it is for
     * @return null when there is none for it
     */
    @Nullable
    private static StandAnimationState madeForStands(StandEntity stand, String clip, float ticks) {
        List<ResourceLocation> files = List.of(ownFile(stand), LoanSetup.CLIPS);
        for (String prefix : prefixes(stand)) {
            String name = prefix + clip;
            ActionAnimIdentifier wanted = ActionAnimIdentifier.getOrCreate(name, false);
            for (ResourceLocation file : files) {
                AnimationSet clips = AnimationLoader.getInstance().getAnimSet(file);
                if (clips != null && clips.getOwnNamedAnim(wanted, stand.isArmsOnlyMode()) != null) {
                    return new StandAnimationState(file, name, ticks);
                }
            }
        }
        return null;
    }

    private static ResourceLocation ownFile(StandEntity stand) {
        ResourceLocation type = stand.getStandType();
        return LoanSetup.CLIPS.withSuffix("/" + type.getNamespace() + "/" + type.getPath());
    }

    /**
     * What such a clip may begin with, in the core's order: Silver Chariot rests otherwise without its rapier or its armour. All other
     * Stands have both. Red Hot Chili Pepper floats beside its user and stands on its legs away from them.
     */
    private static List<String> prefixes(StandEntity stand) {
        List<String> prefixes = new ArrayList<>(3);
        if (isOnItsLegs(stand)) {
            prefixes.add(OF_STAND + "grounded_");
        }
        if (!stand.isSilverChariotRapierVisible()) {
            prefixes.add(OF_STAND + "no_rapier_");
        }
        if (!stand.isSilverChariotArmorVisible()) {
            prefixes.add(OF_STAND + "no_armor_");
        }
        prefixes.add(OF_STAND);
        return prefixes;
    }

    /** The other way round it is what RhcpRenderer calls floating. */
    static boolean isOnItsLegs(StandEntity stand) {
        return !stand.standHasNoGravity && !stand.isNoGravity() && (stand.isManuallyControlled() || !stand.followingUserIsEnabled());
    }

    private static String withArm(String clip, LivingEntity body, InteractionHand hand) {
        return clip + "_" + SwordHand.arm(body, hand).name().toLowerCase(Locale.ROOT);
    }
}
