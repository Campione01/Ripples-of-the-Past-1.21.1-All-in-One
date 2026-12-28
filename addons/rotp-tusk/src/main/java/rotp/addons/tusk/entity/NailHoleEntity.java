package rotp.addons.tusk.entity;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.ability.Act4Nails;
import rotp.addons.tusk.state.HoleControl;
import rotp.addons.tusk.state.HoleTargetMark;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.addons.tusk.util.ExecutionDeathLock;
import rotp.addons.tusk.util.HoleSurfaceFrame;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

public class NailHoleEntity extends Entity {
    private static final EntityDataAccessor<Direction> NORMAL =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.DIRECTION);
    private static final EntityDataAccessor<Integer> ACT =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> CONTROLLED =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ENTRY =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> EXPANDED =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> INFINITE =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> TIME_STOP_SLOW =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> EXECUTION_LOCK =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> EXECUTION_NAIL =
            SynchedEntityData.defineId(NailHoleEntity.class, EntityDataSerializers.BOOLEAN);

    public static final float EXPANDED_WIDTH = 2.2727273F;
    public static final double ACT3_ROAM_SPEED = 0.043333333333333335;
    private static final double ACT4_SEARCH_RANGE = 16.0;

    private float visualWidth = 1.0F;
    private float previousWidth = 1.0F;
    private boolean golden;
    private boolean executionSpinEligible;
    private boolean carrierGolden;
    private Vec3 clientTrailPoint;
    private Direction clientTrailNormal;
    private Direction clientSurfaceNormal;
    private int lerpSteps;
    private Vec3 lerpTarget;
    private boolean localPilot;
    private boolean snapNextLerp;

    private SurfacePath.Face face;
    private UUID targetId;
    private UUID homingTarget;
    private int markRevision = -1;
    private int remaining = 200;
    private int repath;
    private int soundDelay;
    private float inheritedDamage = 5.0F;
    private List<SurfacePath.Step> path = List.of();
    private int pathIndex;
    private final Map<UUID, Integer> contactTicks = new HashMap<>();
    private long createdAt;
    private Vec3 roam = Vec3.ZERO;
    private Direction roamNormal = Direction.UP;
    private int roamTicks;

    public NailHoleEntity(EntityType<? extends NailHoleEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        TuskTimeStop.trackSlowFlag(this, slow -> entityData.set(TIME_STOP_SLOW, slow));
    }

    public NailHoleEntity(LivingEntity owner, BlockHitResult hit, boolean golden) {
        this(owner, hit, golden, (float) ((golden ? 10 : 5) * TuskConfig.damage(TuskAddon.ACT_2)));
    }

    public NailHoleEntity(LivingEntity owner, BlockHitResult hit, boolean golden, float damage) {
        this(TuskAddon.NAIL_HOLE_ENTITY.get(), owner.level());
        entityData.set(OWNER, Optional.of(owner.getUUID()));
        this.golden = golden;
        inheritedDamage = Float.isFinite(damage) ? Math.max(0.0F, damage) : 0.0F;
        face = SurfacePath.faceAt(level(), hit.getBlockPos(), hit.getDirection(), hit.getLocation());
        remaining = TuskConfig.holeLifetimeTicks(TuskAddon.ACT_2);
        entityData.set(NORMAL, hit.getDirection());
        setPos(hit.getLocation().add(SurfacePath.normal(hit.getDirection()).scale(SurfacePath.GAP)));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(NORMAL, Direction.UP);
        builder.define(ACT, TuskAddon.ACT_2);
        builder.define(OWNER, Optional.empty());
        builder.define(CONTROLLED, false);
        builder.define(ENTRY, false);
        builder.define(EXPANDED, false);
        builder.define(INFINITE, false);
        builder.define(TIME_STOP_SLOW, false);
        builder.define(EXECUTION_NAIL, false);
        builder.define(EXECUTION_LOCK, false);
    }

    public void setAct3() {
        entityData.set(ACT, TuskAddon.ACT_3);
        remaining = TuskConfig.holeLifetimeTicks(TuskAddon.ACT_3);
        createdAt = level().getGameTime();
    }

    public void setAct4(boolean infinite) {
        entityData.set(ACT, TuskAddon.ACT_4);
        entityData.set(INFINITE, infinite);
        int lifetime = infinite ? TuskConfig.cavalryHoleLifetimeTicks() : TuskConfig.holeLifetimeTicks(TuskAddon.ACT_4);
        remaining = infinite && lifetime == 0 ? -1 : lifetime;
        createdAt = level().getGameTime();
    }

    void inheritShot(UUID target, boolean carrierGolden) {
        homingTarget = target;
        this.carrierGolden = carrierGolden;
    }

    public boolean carrierGolden() {
        return carrierGolden;
    }

    public int getAct() {
        return entityData.get(ACT);
    }

    public long createdAt() {
        return createdAt;
    }

    public int getRemainingTicks() {
        return isInfiniteHole() && remaining < 0 ? Integer.MAX_VALUE : remaining;
    }

    public float getInheritedDamage() {
        return inheritedDamage;
    }

    public boolean ownedBy(LivingEntity user) {
        return user != null && entityData.get(OWNER).filter(user.getUUID()::equals).isPresent();
    }

    public UUID ownerId() {
        return entityData.get(OWNER).orElse(null);
    }

    public LivingEntity getUser() {
        UUID owner = ownerId();
        if (owner == null) {
            return null;
        }
        if (level() instanceof ServerLevel level) {
            return level.getEntity(owner) instanceof LivingEntity user ? user : null;
        }
        return level().getPlayerByUUID(owner);
    }

    public boolean isEntryHole() {
        return entityData.get(ENTRY);
    }

    public void setEntryHole() {
        setAct3();
        entityData.set(ENTRY, true);
        setControlled(true);
    }

    @Override
    public boolean shouldBeSaved() {
        return !isEntryHole();
    }

    public boolean isControlled() {
        return entityData.get(CONTROLLED);
    }

    public void setControlled(boolean controlled) {
        entityData.set(CONTROLLED, controlled);
        if (!controlled) {
            setExpanded(false);
        }
        setDeltaMovement(Vec3.ZERO);
    }

    public boolean isExpanded() {
        return entityData.get(EXPANDED);
    }

    public void setExpanded(boolean expanded) {
        entityData.set(EXPANDED, expanded);
    }

    public boolean isInfiniteHole() {
        return entityData.get(INFINITE);
    }

    public boolean isExecutionNail() {
        return entityData.get(EXECUTION_NAIL);
    }

    public void setExecutionNail(boolean active, boolean spinEligible) {
        entityData.set(EXECUTION_NAIL, active);
        entityData.set(EXECUTION_LOCK, active && homingTarget != null);
        executionSpinEligible = active && spinEligible;
    }

    public boolean executionLocked() {
        return entityData.get(EXECUTION_LOCK);
    }

    public boolean executionSpinEligible() {
        return executionSpinEligible;
    }

    public boolean timeStopSlow() {
        return entityData.get(TIME_STOP_SLOW);
    }

    public float visualWidth(float partial) {
        return level().isClientSide() ? Mth.lerp(partial, previousWidth, visualWidth) : expansionWidth();
    }

    private float expansionWidth() {
        return isExpanded() ? EXPANDED_WIDTH : 1.0F;
    }

    @Override
    public int getTeamColor() {
        return getAct() == TuskAddon.ACT_3 ? 0x28D6FF : super.getTeamColor();
    }

    public Direction getSurfaceNormal() {
        return level().isClientSide() && clientSurfaceNormal != null ? clientSurfaceNormal : entityData.get(NORMAL);
    }

    public SurfacePath.Face getSurface() {
        return face;
    }

    public void localPilot(boolean active) {
        if (level().isClientSide() && localPilot != active) {
            localPilot = active;
            if (active && lerpSteps > 2) {
                lerpSteps = 2;
            }
        }
    }

    @Override
    public void syncPacketPositionCodec(double x, double y, double z) {
        super.syncPacketPositionCodec(x, y, z);
        // The client rebases here for teleports and sets the codec directly for relative movement.
        snapNextLerp = level().isClientSide();
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        snapNextLerp = false;
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        if (!level().isClientSide()) {
            super.lerpTo(x, y, z, yaw, pitch, steps);
            return;
        }

        Vec3 target = new Vec3(x, y, z);
        setYRot(yaw);
        setXRot(pitch);
        boolean snap = snapNextLerp;
        snapNextLerp = false;
        if (!snap && position().distanceToSqr(target) <= 16.0) {
            lerpTarget = target;
            lerpSteps = localPilot ? 2 : 3;
        } else {
            setPos(target);
            xo = x;
            yo = y;
            zo = z;
            lerpSteps = 0;
            lerpTarget = null;
            clientTrailPoint = null;
        }
    }

    @Override
    public double lerpTargetX() {
        return lerpTarget != null ? lerpTarget.x : getX();
    }

    @Override
    public double lerpTargetY() {
        return lerpTarget != null ? lerpTarget.y : getY();
    }

    @Override
    public double lerpTargetZ() {
        return lerpTarget != null ? lerpTarget.z : getZ();
    }

    private void tickClientPosition() {
        xo = getX();
        yo = getY();
        zo = getZ();
        Direction next = entityData.get(NORMAL);
        if (clientSurfaceNormal == null) {
            clientSurfaceNormal = next;
        } else if (clientSurfaceNormal != next) {
            clientSurfaceNormal = next;
            if (lerpTarget != null) {
                setPos(lerpTarget);
            }
            lerpSteps = 0;
            xo = getX();
            yo = getY();
            zo = getZ();
            clientTrailPoint = null;
        }

        if (lerpSteps > 0 && lerpTarget != null) {
            setPos(position().lerp(lerpTarget, 1.0 / lerpSteps));
            lerpSteps--;
        }
    }

    public Vec3 vortexAnchor(float partial) {
        if (level().isClientSide() && getAct() != TuskAddon.ACT_3 && clientTrailPoint != null) {
            return clientTrailPoint.subtract(SurfacePath.normal(getSurfaceNormal()).scale(0.025));
        }
        return getPosition(partial);
    }

    private void tickClient() {
        previousWidth = visualWidth;
        visualWidth = Mth.approach(visualWidth, expansionWidth(), 0.2121212F);
        tickClientPosition();

        Direction normal = getSurfaceNormal();
        Vec3 point = trailHead(position().subtract(new Vec3(xo, yo, zo)));
        int count = clientTrailPoint != null && clientTrailNormal == normal
                ? Mth.clamp((int) Math.ceil(clientTrailPoint.distanceTo(point) / 0.3 - 0.001), 1, 4)
                : 1;
        for (int i = 1; i <= count; i++) {
            Vec3 sample = clientTrailPoint == null ? point : clientTrailPoint.lerp(point, (double) i / count);
            level().addParticle(TuskAddon.NAIL_HOLE.get(), sample.x, sample.y, sample.z,
                    normal.get3DDataValue(), getId(), 0.0);
        }
        if (tickCount % 2 == 0) {
            level().addParticle(TuskAddon.HOLE_VORTEX.get(), getX(), getY(), getZ(),
                    normal.get3DDataValue(), getId(), 0.0);
        }
        if (isInfiniteHole() && clientTrailPoint != null) {
            double distance = clientTrailPoint.distanceTo(point);
            if (distance > 0.001 && distance <= 4.0) {
                int samples = Math.min(8, (int) Math.ceil(distance / 0.22));
                for (int i = 0; i < samples; i++) {
                    Vec3 sample = clientTrailPoint.lerp(point, (i + 0.5) / samples);
                    level().addParticle(TuskAddon.STEEL_SPIN_TRAIL.get(), sample.x, sample.y, sample.z,
                            0.0, getId(), 0.0);
                }
            }
        }
        clientTrailPoint = point;
        clientTrailNormal = normal;
    }

    private Vec3 trailHead(Vec3 movement) {
        Vec3 normal = SurfacePath.normal(getSurfaceNormal());
        Vec3 tangent = movement.subtract(normal.scale(movement.dot(normal)));
        if (tangent.lengthSqr() > 1.0) {
            tangent = Vec3.ZERO;
        }

        Vec3 candidate = position().add(tangent);
        BlockHitResult hit = level().clip(new ClipContext(candidate.add(normal.scale(0.08)),
                candidate.subtract(normal.scale(0.12)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hit.getType() == Type.BLOCK && hit.getDirection() == getSurfaceNormal()
                ? hit.getLocation().add(normal.scale(0.04))
                : position().add(normal.scale(0.025));
    }

    public void playSpawnSound() {
        if (!level().isClientSide()) {
            playMoveSound(SoundSource.PLAYERS);
        }
    }

    private void playMoveSound(SoundSource source) {
        level().playSound(null, getX(), getY(), getZ(), TuskAddon.HOLE_MOVE.get(), source, 1.0F, 1.0F);
        soundDelay = 22;
    }

    public void moveControlled(Vec3 wish) {
        if (!level().isClientSide() && getAct() == TuskAddon.ACT_3 && isControlled() && wish.lengthSqr() >= 1.0E-9) {
            moveSurface(wish, 0.2);
        }
    }

    private void moveSurface(Vec3 wish, double speed) {
        Direction direction = getSurfaceNormal();
        Vec3 normal = SurfacePath.normal(direction);
        Vec3 movement = wish.subtract(normal.scale(wish.dot(normal)));
        if (movement.lengthSqr() < 1.0E-9) {
            return;
        }

        movement = movement.normalize().scale(Math.min(speed, wish.length()));
        Vec3 desired = position().add(movement);
        BlockHitResult hit = SurfacePath.clip(level(), position(), desired);
        if (hit.getType() != Type.BLOCK) {
            hit = SurfacePath.clip(level(), desired.add(normal.scale(0.12)),
                    desired.subtract(normal.scale(direction == Direction.UP ? 1.1 : 0.65)));
        }
        if (hit.getType() != Type.BLOCK) {
            Vec3 edge = desired.subtract(normal.scale(0.2));
            hit = SurfacePath.clip(level(), edge, edge.subtract(movement.normalize().scale(0.5)));
        }
        if (hit.getType() != Type.BLOCK) {
            return;
        }

        SurfacePath.Face next = SurfacePath.faceAt(level(), hit.getBlockPos(), hit.getDirection(), hit.getLocation());
        if (SurfacePath.exposed(level(), next)) {
            Vec3 point = hit.getLocation().add(SurfacePath.normal(hit.getDirection()).scale(SurfacePath.GAP));
            setDeltaMovement(point.subtract(position()));
            setPos(point);
            face = next;
            entityData.set(NORMAL, hit.getDirection());
            if (--soundDelay <= 0) {
                playMoveSound(SoundSource.PLAYERS);
            }
        }
    }

    @Override
    public void tick() {
        if (!TuskTimeStop.step(this)) {
            --tickCount;
            return;
        }
        super.tick();
        if (level().isClientSide()) {
            tickClient();
            return;
        }

        LivingEntity user = getUser();
        if (isEntryHole()) {
            tickEntry(user);
            return;
        }

        boolean expired = remaining >= 0 && --remaining <= 0;
        if (user == null || !user.isAlive() || user.isRemoved() || expired || !SurfacePath.exposed(level(), face)) {
            discard();
            return;
        }
        if (isInfiniteHole()) {
            TuskEntity stand = Act4Nails.stand(user);
            if (stand == null || !stand.carriesNail(this)) {
                discard();
                return;
            }
        } else {
            double maxDistance = StandUserSize.stand(user).rangeScale()
                    * (getAct() == TuskAddon.ACT_3 ? Math.max(100, TuskConfig.holeControlRange()) : 80.0);
            if (distanceToSqr(user) > maxDistance * maxDistance) {
                discard();
                return;
            }
        }

        if (getAct() == TuskAddon.ACT_3) {
            if (isControlled()) {
                setDeltaMovement(Vec3.ZERO);
            } else {
                roam(user);
            }
            contactDamage(user);
        } else {
            pursue(user);
        }
    }

    private void tickEntry(LivingEntity user) {
        TuskState state = TuskAddon.state(user);
        if (state == null || !user.isAlive() || user.isRemoved()) {
            discard();
            return;
        }
        HoleControl control = state.holes();
        if (control.active() && control.entryHole() == this) {
            setDeltaMovement(Vec3.ZERO);
            contactDamage(user);
        } else {
            discard();
        }
    }

    private boolean validTarget(LivingEntity user, LivingEntity target) {
        return target != null
                && target != user
                && target.isAlive()
                && !target.isRemoved()
                && !target.isSpectator()
                && target.level() == level()
                && (!(target instanceof HoleBodyEntity body) || body.owner() != user)
                && (!(target instanceof StandEntity stand) || stand.getUser() != user)
                && (!(target instanceof Player player)
                        || !player.isCreative() && (!(user instanceof Player attacker) || attacker.canHarmPlayer(player)))
                && !Act4AutoTargets.protectedTeam(user, target);
    }

    private LivingEntity markedTarget(LivingEntity user) {
        TuskState state = TuskAddon.state(user);
        if (state == null) {
            return null;
        }

        HoleTargetMark mark = state.holeMark();
        if (markRevision != mark.revision()) {
            markRevision = mark.revision();
            targetId = null;
            path = List.of();
            pathIndex = 0;
            repath = 0;
        }
        LivingEntity target = mark.target();
        return validTarget(user, target) ? target : null;
    }

    public boolean tracks(LivingEntity target) {
        // ACT3 holes deal contact damage to multiple creatures and may be in use for hole control.
        if (getAct() == TuskAddon.ACT_3 || isControlled() || isEntryHole()) {
            return false;
        }
        LivingEntity user = getUser();
        if (user == null || !validTarget(user, target)) {
            return false;
        }
        if (homingTarget != null && level() instanceof ServerLevel server
                && server.getEntity(homingTarget) instanceof LivingEntity homing && validTarget(user, homing)) {
            return homing == target;
        }
        TuskState state = TuskAddon.state(user);
        HoleTargetMark mark = state != null ? state.holeMark() : null;
        LivingEntity marked = mark != null ? mark.target() : null;
        if (validTarget(user, marked)) {
            return marked == target;
        }
        return (mark == null || markRevision == mark.revision()) && target.getUUID().equals(targetId);
    }

    public double getPursuitSpeed() {
        return 0.3 * (isInfiniteHole() ? 1.8 : golden ? 1.5 : 1.0);
    }

    private LivingEntity pursuitTarget(LivingEntity user) {
        if (homingTarget != null && level() instanceof ServerLevel server) {
            if (server.getEntity(homingTarget) instanceof LivingEntity target && validTarget(user, target)) {
                return target;
            }
            homingTarget = null;
        }

        LivingEntity marked = markedTarget(user);
        if (marked != null) {
            return marked;
        }
        if (getAct() != TuskAddon.ACT_4) {
            LivingEntity last = user.getLastHurtMob();
            return validTarget(user, last) ? last : null;
        }
        double range = ACT4_SEARCH_RANGE * StandUserSize.stand(user).rangeScale();
        if (targetId != null && level() instanceof ServerLevel server
                && server.getEntity(targetId) instanceof LivingEntity target && validAutomaticTarget(user, target)
                && target.distanceToSqr(position()) <= range * range) {
            return target;
        }

        return TuskMultipartTargets.livingIn(level(), getBoundingBox().inflate(range),
                        target -> validAutomaticTarget(user, target))
                .stream()
                .min(Comparator.comparingDouble((LivingEntity target) -> target.distanceToSqr(position()))
                        .thenComparing(Entity::getUUID))
                .orElse(null);
    }

    private boolean validAutomaticTarget(LivingEntity user, LivingEntity target) {
        return !(target instanceof StandEntity) && validTarget(user, target);
    }

    private boolean canHit(LivingEntity target) {
        return SurfacePath.distanceToBox(position(), target.getBoundingBox()) <= 0.65
                && SurfacePath.clear(level(), position(), target.getBoundingBox().getCenter());
    }

    private void pursue(LivingEntity user) {
        LivingEntity target = pursuitTarget(user);
        entityData.set(EXECUTION_LOCK, isExecutionNail() && target != null);
        if (target == null) {
            path = List.of();
            targetId = null;
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (!target.getUUID().equals(targetId)) {
            targetId = target.getUUID();
            path = List.of();
            repath = 0;
        }
        if (canHit(target)) {
            impact(user, target);
            return;
        }

        if (approachContact(target)) {
            path = List.of();
            repath = 0;
        } else {
            if (--repath <= 0 && pathIndex >= path.size()) {
                path = SurfacePath.find(level(), face, target.getBoundingBox());
                pathIndex = 0;
                repath = 10;
            }
            if (pathIndex < path.size()) {
                SurfacePath.Step step = path.get(pathIndex);
                if (!SurfacePath.exposed(level(), step.face())) {
                    path = List.of();
                    repath = 0;
                    return;
                }
                followPursuitStep(step);
                if (soundDelay-- <= 0) {
                    playMoveSound(user.getSoundSource());
                }
            }

            if (repath <= 0 && pathIndex < path.size()
                    && path.get(Math.max(0, pathIndex - 1)).face().equals(face)
                    && position().distanceToSqr(SurfacePath.point(level(), face)) < 0.001) {
                path = List.of();
                repath = 0;
            }
        }
        if (canHit(target)) {
            impact(user, target);
        }
    }

    private boolean approachContact(LivingEntity target) {
        Vec3 contact = SurfacePath.contactPoint(level(), face, target.getBoundingBox());
        if (contact == null || SurfacePath.distanceToBox(contact, target.getBoundingBox()) > 0.65
                || !SurfacePath.clear(level(), position(), contact)
                || !SurfacePath.clear(level(), contact, target.getBoundingBox().getCenter())) {
            return false;
        }

        Vec3 delta = contact.subtract(position());
        double length = delta.length();
        if (length > 1.0E-4) {
            Vec3 step = delta.scale(Math.min(getPursuitSpeed(), length) / length);
            setPos(position().add(step));
            setDeltaMovement(step);
        }
        return true;
    }

    private void followPursuitStep(SurfacePath.Step step) {
        Vec3 delta = step.point().subtract(position());
        double length = delta.length();
        if (length < 0.001) {
            entityData.set(NORMAL, step.normal());
            face = step.face();
            pathIndex++;
            setDeltaMovement(Vec3.ZERO);
        } else if (SurfacePath.clear(level(), position(), step.point())) {
            double speed = getPursuitSpeed();
            Vec3 movement = delta.scale(Math.min(speed, length) / length);
            setDeltaMovement(movement);
            setPos(position().add(movement));
            if (length <= speed) {
                face = step.face();
                entityData.set(NORMAL, step.normal());
                pathIndex++;
            }
        } else {
            path = List.of();
            repath = 0;
            setDeltaMovement(Vec3.ZERO);
        }
    }

    private void roam(LivingEntity user) {
        LivingEntity target = markedTarget(user);
        if (target == null) {
            double range = 5.0 * StandUserSize.moveSizeScale(user);
            target = TuskMultipartTargets.livingIn(level(), getBoundingBox().inflate(range),
                            entity -> entity instanceof Enemy
                                    && !(entity instanceof NeutralMob)
                                    && !(entity instanceof Piglin)
                                    && validTarget(user, entity)
                                    && entity.distanceToSqr(position()) <= range * range)
                    .stream()
                    .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(position())))
                    .orElse(null);
        }

        if (target == null) {
            wander();
        } else if (SurfacePath.distanceToBox(position(), target.getBoundingBox()) <= 0.25) {
            setDeltaMovement(Vec3.ZERO);
        } else {
            roamToward(target);
        }
    }

    private void wander() {
        path = List.of();
        targetId = null;
        Direction normal = getSurfaceNormal();
        if (--roamTicks <= 0 || roam.lengthSqr() < 0.1) {
            Quaternionf frame = HoleSurfaceFrame.turn(Direction.UP, normal, new Vec3(0.0, 0.0, 1.0));
            roam = HoleSurfaceFrame.movement(frame, random.nextFloat() * 360.0F, 1.0F, 0.0F);
            roamNormal = normal;
            roamTicks = 20 + random.nextInt(41);
        }

        if (roamNormal != normal) {
            roam = HoleSurfaceFrame.transport(roam, roamNormal, normal);
            roamNormal = normal;
        }

        Vec3 old = position();
        moveSurface(roam.scale(ACT3_ROAM_SPEED), ACT3_ROAM_SPEED);
        if (position().distanceToSqr(old) < 1.0E-8) {
            roamTicks = 0;
        }
    }

    private void roamToward(LivingEntity target) {
        Vec3 contact = SurfacePath.contactPoint(level(), face, target.getBoundingBox());
        if (contact != null && SurfacePath.distanceToBox(contact, target.getBoundingBox()) <= 0.45
                && SurfacePath.clear(level(), position(), contact)) {
            Vec3 delta = contact.subtract(position());
            if (delta.lengthSqr() > 1.0E-8) {
                moveSurface(delta.normalize().scale(Math.min(ACT3_ROAM_SPEED, delta.length())), ACT3_ROAM_SPEED);
            }
            return;
        }

        if (!target.getUUID().equals(targetId) || --repath <= 0 && pathIndex >= path.size()) {
            targetId = target.getUUID();
            path = SurfacePath.find(level(), face, target.getBoundingBox());
            pathIndex = 0;
            repath = 10;
        }

        if (pathIndex < path.size()) {
            SurfacePath.Step step = path.get(pathIndex);
            if (!SurfacePath.exposed(level(), step.face()) || !SurfacePath.clear(level(), position(), step.point())) {
                path = List.of();
                repath = 0;
                return;
            }

            Vec3 delta = step.point().subtract(position());
            double length = delta.length();
            if (length <= ACT3_ROAM_SPEED) {
                setPos(step.point());
                entityData.set(NORMAL, step.normal());
                face = step.face();
                pathIndex++;
            } else {
                setPos(position().add(delta.scale(ACT3_ROAM_SPEED / length)));
            }
            setDeltaMovement(delta.scale(length < 1.0E-8 ? 0.0 : Math.min(ACT3_ROAM_SPEED, length) / length));
        }
    }

    private void impact(LivingEntity user, LivingEntity target) {
        TuskEntity stand = isExecutionNail() ? Act4Nails.stand(user) : null;
        boolean held = stand != null && stand.executionCarrier(this);
        if (held) {
            ExecutionDeathLock.acquire(target, stand);
        }
        boolean hurt = hurtTarget(user, target, inheritedDamage);
        if (isExecutionNail()) {
            if (held && (!hurt || !stand.beginNailImpact(this, target, false))) {
                ExecutionDeathLock.release(target, stand);
            }
        } else if (hurt && isInfiniteHole()) {
            Act4Nails.impact(user, this, target);
        }
        level().playSound(null, getX(), getY(), getZ(), TuskAddon.HOLE_IMPACT.get(), user.getSoundSource(),
                1.0F, 0.9F + random.nextFloat() * 0.2F);
        discard();
    }

    private void contactDamage(LivingEntity user) {
        for (LivingEntity target : TuskMultipartTargets.livingIn(level(), getBoundingBox().inflate(1.0),
                entity -> validTarget(user, entity)
                        && SurfacePath.distanceToBox(position(), entity.getBoundingBox()) <= 1.0
                        && SurfacePath.clear(level(), position(), entity.getBoundingBox().getCenter()))) {
            if (tickCount - contactTicks.getOrDefault(target.getUUID(), -1000) >= 5) {
                contactTicks.put(target.getUUID(), tickCount);
                hurtContact(user, target);
            }
        }
        if (tickCount % 100 == 0) {
            contactTicks.values().removeIf(last -> tickCount - last > 10);
        }
    }

    public boolean hurtContact(LivingEntity user, LivingEntity target) {
        return !level().isClientSide() && getAct() == TuskAddon.ACT_3 && ownedBy(user)
                && validTarget(user, target) && hurtTarget(user, target, inheritedDamage / 3.0F);
    }

    private boolean hurtTarget(LivingEntity user, LivingEntity target, float amount) {
        DamageSource source = DamageUtil.make(level(), ModDamageTypes.STAND_ATTACK, this, user);
        DamageSourceModified modified = (DamageSourceModified) source;
        modified.jojo_ripples$setStandPower(StandPower.get(user));
        modified.jojo_ripples$modifyKnockback(0.0F, isInfiniteHole() ? 1.0F : 0.0F);
        if (target instanceof Player || target instanceof HoleBodyEntity body && body.owner() instanceof Player) {
            amount *= 0.6F;
        }
        return DamageUtil.hurtThroughInvulTicks(TuskMultipartTargets.firstBodyPart(target), source,
                isExecutionNail() ? 1.0F : amount);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && isInfiniteHole()) {
            TuskEntity.onNailCarrierRemoved(getUser(), this);
        }
        super.remove(reason);
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        entityData.get(OWNER).ifPresent(owner -> tag.putUUID("Owner", owner));
        tag.putLong("CreatedAt", createdAt);
        tag.putInt("Remaining", remaining);
        tag.putInt("Act", getAct());
        tag.putBoolean("Golden", golden);
        tag.putFloat("NailDamage", inheritedDamage);
        if (isInfiniteHole()) {
            tag.putBoolean("Infinite", true);
            tag.putBoolean("CarrierGolden", carrierGolden);
            tag.putBoolean("ExecutionNail", isExecutionNail());
            tag.putBoolean("ExecutionSpinEligible", executionSpinEligible);
            if (homingTarget != null) {
                tag.putUUID("HomingTarget", homingTarget);
            }
        }
        if (face != null) {
            tag.putLong("Support", face.block().asLong());
            tag.putInt("Normal", face.normal().get3DDataValue());
            SurfacePath.Patch patch = face.patch();
            if (patch != null) {
                CompoundTag surface = new CompoundTag();
                surface.putDouble("Plane", patch.plane());
                surface.putDouble("MinU", patch.minU());
                surface.putDouble("MaxU", patch.maxU());
                surface.putDouble("MinV", patch.minV());
                surface.putDouble("MaxV", patch.maxV());
                tag.put("SurfacePatch", surface);
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        createdAt = tag.getLong("CreatedAt");
        entityData.set(ACT, Mth.clamp(tag.getInt("Act"), TuskAddon.ACT_2, TuskAddon.ACT_4));
        entityData.set(INFINITE, getAct() == TuskAddon.ACT_4 && tag.getBoolean("Infinite"));
        carrierGolden = isInfiniteHole() && tag.getBoolean("CarrierGolden");
        golden = tag.getBoolean("Golden");
        homingTarget = isInfiniteHole() && tag.hasUUID("HomingTarget") ? tag.getUUID("HomingTarget") : null;
        setExecutionNail(isInfiniteHole() && tag.getBoolean("ExecutionNail"), tag.getBoolean("ExecutionSpinEligible"));
        entityData.set(OWNER, tag.hasUUID("Owner") ? Optional.of(tag.getUUID("Owner")) : Optional.empty());
        setControlled(false);
        remaining = Mth.clamp(tag.getInt("Remaining"), isInfiniteHole() ? -1 : 0, 1728000);
        float damage = tag.contains("NailDamage") ? tag.getFloat("NailDamage") : 5.0F;
        inheritedDamage = Float.isFinite(damage) ? Math.max(0.0F, damage) : 0.0F;
        if (tag.contains("Support")) {
            BlockPos support = BlockPos.of(tag.getLong("Support"));
            Direction normal = Direction.from3DDataValue(tag.getInt("Normal"));
            SurfacePath.Patch patch = null;
            if (tag.contains("SurfacePatch", Tag.TAG_COMPOUND)) {
                CompoundTag surface = tag.getCompound("SurfacePatch");
                SurfacePath.Patch saved = new SurfacePath.Patch(surface.getDouble("Plane"),
                        surface.getDouble("MinU"), surface.getDouble("MaxU"),
                        surface.getDouble("MinV"), surface.getDouble("MaxV"));
                if (saved.valid()) {
                    patch = saved;
                }
            }
            face = patch != null ? new SurfacePath.Face(support, normal, patch)
                    : SurfacePath.faceAt(level(), support, normal, position());
            entityData.set(NORMAL, face.normal());
        }
        clientTrailPoint = null;
    }
}
