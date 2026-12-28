package rotp.addons.tusk.state;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act1PointShot;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;

public final class HoleTargetMark {
    public static final double RANGE = 64.0;
    public static final double MIN_AIM_PADDING = 0.6;
    public static final double MAX_AIM_PADDING = 3.0;
    private static final double AIM_SPREAD = Math.tan(Math.toRadians(3.0));

    private final LivingEntity owner;
    private final TuskState state;
    private UUID targetId;
    private int clientId = -1;
    private int revision;
    private LivingEntity serverTarget;
    private long pickTick = Long.MIN_VALUE;
    private int pickContext = -1;
    private LivingEntity picked;
    private ResourceKey<Level> dimension;

    public HoleTargetMark(LivingEntity owner, TuskState state) {
        this.owner = owner;
        this.state = state;
    }

    public boolean active() {
        return targetId != null;
    }

    public int revision() {
        return revision;
    }

    private Entity resolveTarget() {
        if (!active()) {
            return null;
        }
        if (owner.level() instanceof ServerLevel level) {
            return level.getEntity(targetId);
        }
        return clientId >= 0 ? owner.level().getEntity(clientId) : null;
    }

    public LivingEntity target() {
        return resolveTarget() instanceof LivingEntity target && target.isAlive() && !target.isRemoved() ? target : null;
    }

    public boolean valid(LivingEntity entity) {
        return entity != null && entity != owner && entity.isAlive() && !entity.isRemoved() && !entity.isSpectator()
                && entity.level() == owner.level() && !(entity instanceof HoleBodyEntity)
                && !Act4AutoTargets.protectedTeam(owner, entity)
                && (!(entity instanceof Player target) || !target.isCreative()
                        && (!(owner instanceof Player attacker) || attacker.canHarmPlayer(target)));
    }

    public LivingEntity selected() {
        HoleControl control = state.holes();
        LivingEntity view = Act1PointShot.aimView(owner);
        Vec3 start = control.active() ? control.eye() : view.getEyePosition();
        Vec3 look = (control.active() ? control.look() : view.getLookAngle()).normalize();
        int context = control.active() ? control.id() : view.getId();
        Level level = owner.level();
        if (level.isClientSide() && pickTick == level.getGameTime() && pickContext == context) {
            return picked != null && !picked.isRemoved() ? picked : null;
        }
        double reach = RANGE * StandUserSize.stand(owner).rangeScale();
        Vec3 end = start.add(look.scale(reach));
        BlockHitResult wall = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, view));
        if (wall.getType() == HitResult.Type.BLOCK) {
            end = wall.getLocation();
        }

        LivingEntity direct = null;
        LivingEntity assisted = null;
        double nearest = start.distanceToSqr(end);
        double bestAngle = Double.POSITIVE_INFINITY;
        double bestDistance = Double.POSITIVE_INFINITY;
        AABB search = new AABB(start, end).inflate(MAX_AIM_PADDING);
        for (Entity contact : TargetContacts.candidates(level, owner, search, null)) {
            if (!(TargetContacts.owner(contact) instanceof LivingEntity entity) || !valid(entity)
                    || (contact != entity || entity.isMultipartEntity()) && !contact.isPickable()) {
                continue;
            }
            AABB box = contact.getBoundingBox().inflate(contact.getPickRadius());
            double distance = box.contains(start) ? 0.0 : box.clip(start, end).map(start::distanceToSqr).orElse(Double.POSITIVE_INFINITY);
            if (distance < nearest) {
                nearest = distance;
                direct = entity;
            }

            double forward = box.getCenter().subtract(start).dot(look);
            if (forward <= 0.0) {
                continue;
            }
            AABB expanded = box.inflate(Math.min(MAX_AIM_PADDING, MIN_AIM_PADDING + forward * AIM_SPREAD));
            if (!expanded.contains(start) && expanded.clip(start, end).isEmpty()) {
                continue;
            }
            Vec3 ray = start.add(look.scale(Math.min(reach, forward)));
            Vec3 point = new Vec3(Mth.clamp(ray.x, box.minX, box.maxX), Mth.clamp(ray.y, box.minY, box.maxY),
                    Mth.clamp(ray.z, box.minZ, box.maxZ));
            double range = start.distanceToSqr(point);
            if (range > reach * reach) {
                continue;
            }
            BlockHitResult cover = level.clip(new ClipContext(start, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, view));
            if (cover.getType() == HitResult.Type.BLOCK && start.distanceToSqr(cover.getLocation()) < range - 1.0E-5) {
                continue;
            }
            double angle = point.distanceToSqr(ray) / (forward * forward);
            if (angle < bestAngle - 1.0E-9 || Math.abs(angle - bestAngle) < 1.0E-9
                    && (range < bestDistance || range == bestDistance && assisted != null && entity.getId() < assisted.getId())) {
                bestAngle = angle;
                bestDistance = range;
                assisted = entity;
            }
        }
        LivingEntity best = direct != null ? direct : assisted;
        if (level.isClientSide()) {
            pickTick = level.getGameTime();
            pickContext = context;
            picked = best;
        }
        return best;
    }

    public boolean toggle() {
        if (owner.level().isClientSide() || state.getAct() == TuskAddon.ACT_1) {
            return false;
        }
        if (active()) {
            clear(true);
            return true;
        }
        LivingEntity target = selected();
        if (target == null) {
            return false;
        }
        targetId = target.getUUID();
        serverTarget = target;
        clientId = target.getId();
        dimension = owner.level().dimension();
        revision++;
        state.sync();
        return true;
    }

    public void clear(boolean sync) {
        boolean hadMark = active();
        targetId = null;
        serverTarget = null;
        clientId = -1;
        dimension = null;
        if (hadMark) {
            revision++;
            if (sync && !owner.level().isClientSide()) {
                state.sync();
            }
        }
    }

    public void tick() {
        if (owner.level().isClientSide() || !active()) {
            return;
        }
        Entity target = resolveTarget();
        if (!owner.isAlive() || owner.isRemoved() || state.getAct() == TuskAddon.ACT_1 || !TuskAddon.isTuskUser(owner)
                || !owner.level().dimension().equals(dimension)
                || serverTarget != null && (!serverTarget.isAlive() || serverTarget.isRemoved())
                || target instanceof LivingEntity living && !valid(living)) {
            clear(true);
        }
    }

    public void write(CompoundTag tag) {
        tag.putInt("HoleMarkRevision", revision);
        if (active()) {
            tag.putUUID("HoleMark", targetId);
            tag.putInt("HoleMarkEntity", clientId);
        }
    }

    public void read(CompoundTag tag) {
        targetId = tag.hasUUID("HoleMark") ? tag.getUUID("HoleMark") : null;
        clientId = active() && tag.contains("HoleMarkEntity") ? tag.getInt("HoleMarkEntity") : -1;
        revision = tag.getInt("HoleMarkRevision");
        dimension = active() ? owner.level().dimension() : null;
    }
}
