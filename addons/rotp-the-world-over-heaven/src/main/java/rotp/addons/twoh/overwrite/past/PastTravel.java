package rotp.addons.twoh.overwrite.past;

import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.PositionRestrictions;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.subsystems.timestop.TimeStopState;

/** The only way by which a past brings a body to another place. */
final class PastTravel {
    private static final double SAME_PLACE_SQR = 1.0E-6;

    private PastTravel() {}

    /** Its box as seen from its feet. */
    static AABB bounds(Entity being) {
        return being.getBoundingBox().move(being.position().scale(-1));
    }

    /** Refuses a body that cannot be brought there now. */
    static void mayGo(ServerPlayer writer, LivingEntity being, ServerLevel level, Vec3 place) throws PastRefusal {
        if (being.isVehicle()) throw new PastRefusal(Code.NO_PERMISSION);
        if (level != being.level()) {
            if (TwohConfig.overwriteBlocked(level)) throw new PastRefusal(Code.DISABLED);
            if (carriesAway(being, level, writer.getUUID())) throw new PastRefusal(Why.CORPSE_PART);
            if (OverwritePosition.recallCloses(being.level().dimension().location(), level.dimension().location())
                    || !being.canChangeDimensions(being.level(), level)) throw new PastRefusal(Code.NO_PERMISSION);
        }
        if (!PositionRestrictions.canTeleport(being, level.dimension(), place)) throw new PastRefusal(Code.PROTECTED);
    }

    /** Whether a part of the corpse would come into another world because somebody else wrote that. */
    static boolean carriesAway(LivingEntity being, ServerLevel level, UUID author) {
        return level != being.level() && !being.getUUID().equals(author) && StandProof.carriesProtected(being);
    }

    /**
     * @return the body that stands there now, for a creature that came into another world a new one; null when something kept
     *         it here
     */
    @Nullable
    static LivingEntity put(LivingEntity being, ServerLevel level, Vec3 place, float yaw, float pitch) {
        if (!PositionRestrictions.canTeleport(being, level.dimension(), place)) return null;
        being.stopRiding();
        Entity arrived = being;
        if (being.level() != level) {
            arrived = being.changeDimension(new DimensionTransition(level, place, Vec3.ZERO, yaw, pitch, DimensionTransition.PLACE_PORTAL_TICKET));
            if (arrived == null || !arrived.isAddedToLevel()) return null;
        } else if (!being.teleportTo(level, place.x, place.y, place.z, Set.of(), yaw, pitch)) {
            return null;
        }
        if (!(arrived instanceof LivingEntity there) || there.level() != level
                || there.position().distanceToSqr(place) > SAME_PLACE_SQR) return null;
        there.setXRot(pitch);
        there.setYHeadRot(yaw);
        if (there instanceof Mob mob) mob.getNavigation().stop();
        halt(there);
        ReturnPlaces.wake(level, there);
        TimeStopState.repinOrReleaseOnServer(there);
        return there;
    }

    /** Ends whatever throws it about. */
    static void halt(LivingEntity being) {
        being.setDeltaMovement(Vec3.ZERO);
        being.resetFallDistance();
        being.hurtMarked = true;
    }
}
