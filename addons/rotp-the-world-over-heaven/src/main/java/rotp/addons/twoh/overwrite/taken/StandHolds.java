package rotp.addons.twoh.overwrite.taken;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.entityattachment.ComponentUtil;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.nullification.StandStatusOrigins;

/** What a Stand has the body in: an effect aimed at it, a grip, control, possession. */
final class StandHolds {
    private static final ResourceLocation SOURCE = TheWorldOverHeavenAddon.id("hit_taken");

    private StandHolds() {}

    private record Hold(Object id, @Nullable Entity holder, Runnable end) {
        boolean by(TakenHit hit) {
            LivingEntity user = StandNullificationEvent.standUserOf(holder);
            return user != null && user.getUUID().equals(hit.source().attacker());
        }

        boolean beganWith(TakenHit hit) {
            return by(hit) && !hit.before().holds().contains(id);
        }
    }

    static Set<Object> on(ServerPlayer player) {
        var holds = holds(player);
        return holds.isEmpty() ? Set.of() : holds.stream().map(Hold::id).collect(Collectors.toUnmodifiableSet());
    }

    private static List<Hold> holds(ServerPlayer player) {
        List<Hold> holds = new ArrayList<>();
        StandEffectsTarget.getEffectsReadOnly(player).forEach(effect -> {
            var power = effect.getUserPower();
            if (power != null && !effect.isStopped() && effect.endsOnNullification()) {
                holds.add(new Hold(effect, power.getUser(), () -> power.userStandEffects.removeEffect(effect)));
            }
        });
        var possessors = LivingComponentPossession.getEntitiesPossessing(player);
        if (possessors != null) {
            for (var possession : possessors) {
                if (possession.isStandPossession() && !LivingComponentPossession.ANGELO_ROCK.equals(possession.possessionType)) {
                    holds.add(new Hold(possession, possession.getPossessor(), possession::stopPossession));
                }
            }
        }
        var control = EntityComponentController.getCurrentController(player);
        if (control != null && control.isStandControl()) {
            var controller = control.getControllingEntity();
            holds.add(new Hold(controller, controller, () -> EntityComponentController.setControlTarget(controller, null, null)));
        }
        LivingEntity grabber = LivingComponentGrab.getEntityGrabbing(player);
        var grip = grabber == null ? null : ComponentUtil.getExistingDataOrNull(grabber, ModDataAttachmentTypes.LIVING_GRAB);
        if (grip != null && grip.isStandGrab()) {
            holds.add(new Hold(grip, grabber, () -> grip.setGrabTarget(null)));
        }
        return holds;
    }

    /** Whether the blow's Stand still has the body in something that began with the blow. */
    static boolean any(ServerPlayer player, TakenHit hit) {
        return hit.source().power() && holds(player).stream().anyMatch(hold -> hold.beganWith(hit));
    }

    /**
     * Ends what the blow's Stand began on the body and says whether something of it may remain. The add-ons' marks, bombs
     * and infections answer only the nullification of the whole body, so it is asked only where nobody else's state goes
     * with them, or where contact negation ends every one of them each second anyway.
     */
    static boolean end(ServerPlayer player, TakenHit hit) {
        if (!hit.source().power()) return false;
        var holds = holds(player);
        boolean others = !hit.before().holds().isEmpty() || holds.stream().anyMatch(hold -> !hold.by(hit))
                || player.getActiveEffects().stream().anyMatch(effect -> !hit.effects().brought(effect.getEffect())
                        && StandStatusOrigins.hasTrackedEffect(player, effect.getEffect()));
        if (!others || TwohConfig.contactNegation()) {
            StandNullificationEvent.postStandTarget(player, player, SOURCE);
            return false;
        }
        holds.stream().filter(hold -> hold.beganWith(hit)).forEach(hold -> hold.end().run());
        return true;
    }
}
