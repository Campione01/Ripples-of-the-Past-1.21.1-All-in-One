package rotp.addons.softandwet;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.StandUserSize;
import rotp.core.subsystems.target.ActionTargetRange;

import static rotp.addons.softandwet.SoftAndWetTuning.BUBBLE_CONTROL_RANGE;
import static rotp.addons.softandwet.SoftAndWetTuning.BUBBLE_POP_ANGLE;

public final class SoftAndWetPopTargeting {
    private static final double ANGLE_COSINE = Math.cos(Math.toRadians(BUBBLE_POP_ANGLE));

    private SoftAndWetPopTargeting() {}

    public static double range(LivingEntity user) {
        return BUBBLE_CONTROL_RANGE * StandUserSize.stand(user).rangeScale();
    }

    public static Optional<Candidate> pick(Vec3 eyes, Vec3 direction, Iterable<Candidate> ownedCandidates) {
        return pick(eyes, direction, ownedCandidates, BUBBLE_CONTROL_RANGE);
    }

    public static Optional<Candidate> pick(Vec3 eyes, Vec3 direction, Iterable<Candidate> ownedCandidates,
            double range) {
        Vec3 aim = direction.normalize();
        if (aim.lengthSqr() == 0) {
            return Optional.empty();
        }
        Vec3 rayEnd = eyes.add(aim.scale(range));
        Candidate best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Candidate candidate : ownedCandidates) {
            Vec3 toCenter = candidate.bounds().getCenter().subtract(eyes);
            double squared = toCenter.lengthSqr();
            if (!candidate.perceivable() || squared > range * range) {
                continue;
            }
            boolean direct = candidate.bounds().contains(eyes) || candidate.bounds().clip(eyes, rayEnd).isPresent();
            if (!direct && (squared == 0 || aim.dot(toCenter) < ANGLE_COSINE * Math.sqrt(squared))) {
                continue;
            }
            if (squared < distance || squared == distance && best != null && candidate.entityId() < best.entityId()) {
                best = candidate;
                distance = squared;
            }
        }
        return Optional.ofNullable(best);
    }

    public static List<Candidate> candidates(LivingEntity user) {
        UUID owner = user.getUUID();
        Vec3 eyes = ActionTargetRange.standLooker(user).getEyePosition();
        AABB range = new AABB(eyes, eyes).inflate(range(user));
        return user.level().getEntities(user, range,
                entity -> entity.isAlive() && owner.equals(ownerOf(entity))).stream()
                .map(entity -> new Candidate(entity.getId(), entity.getBoundingBox(), canPerceive(user, entity)))
                .toList();
    }

    public static UUID ownerOf(Entity entity) {
        return switch (entity) {
            case PlunderBubbleEntity bubble -> bubble.ownerId();
            case CombatBubbleEntity bubble when bubble.isPopCandidate() -> bubble.ownerId();
            case EncasementBubbleEntity bubble -> bubble.ownerId();
            default -> null;
        };
    }

    private static boolean canPerceive(LivingEntity user, Entity entity) {
        if (PerceptionBlockers.isBlocked(user, entity)) {
            return false;
        }
        Vec3 eyes = ActionTargetRange.standLooker(user).getEyePosition();
        return user.level().clip(new ClipContext(eyes, entity.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user)).getType() == HitResult.Type.MISS;
    }

    public record Candidate(int entityId, AABB bounds, boolean perceivable) {}
}
