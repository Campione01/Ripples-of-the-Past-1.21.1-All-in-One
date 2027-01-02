package rotp.addons.ger.entity;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

import rotp.addons.ger.ability.GerDisablerAbility;
import rotp.addons.ger.damage.GerDamageTypes;
import rotp.addons.ger.damage.GerUnavoidableDamage;
import rotp.addons.ger.evolution.GerEvolutionEntrance;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GerStandEntity extends StandEntity {
    /** An age at which the core neither fades a Stand in nor plays its summon pose. */
    private static final int SETTLED_TICKS = 1000;

    /** Where it came out of the evolution, until it has gone over to its usual place; else null. */
    @Nullable private GerEvolutionEntrance entrance;
    private int entranceTicks;
    /** In degrees: how far round its user the usual place lies from the one it came in at. */
    private float wayRound;
    /** Client: while it is drawn on guard before its user; else null. */
    @Nullable private GerDisablerGuard guard;

    public GerStandEntity(
            EntityType<? extends GerStandEntity> entityType,
            Level level) {
        super(entityType, level);
        // 1.16 GoldExprienceRequiemEntity: behind the user's left shoulder,
        // the mirror of the core default.
        offsetFromUser.idleOffset = new Vec3(0.75D, Y_OFFSET, -0.75D);
        offsetFromUser.idleRotations = StandOffsetFromUser.Rotations.HEAD;
        offsetFromUser.resetToIdle();
    }

    /**
     * Server, before it comes into the world: it stands where the evolution has shown it, and goes to its usual place
     * from there.
     */
    public void appearAt(LivingEntity user, GerEvolutionEntrance place) {
        entrance = place;
        float yaw = place.yaw();
        setPos(user.position().add(entranceOffset(user, place)));
        setYRot(yaw);
        setXRot(0.0F);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
        setOldPosAndRot();
        yBodyRotO = yaw;
        yHeadRotO = yaw;
    }

    /**
     * On both sides: ticks since it came out of the air of a whole evolution, -1 once it is at its usual place or has an
     * order, and -1 after a repeated one.
     */
    public float risenTime(float partialTick) {
        return entrance != null && entrance.inAir() ? entranceTicks + partialTick : -1.0F;
    }

    /** On both sides: whether it is still between the place it came out of any evolution at and its usual one. */
    public boolean isComingIn() {
        return entrance != null;
    }

    private static Vec3 entranceOffset(LivingEntity user, GerEvolutionEntrance entrance) {
        Vec3 offset = entrance.fromUser();
        double toFloor = Math.min(entrance.floorY() - user.getY(), 0.0D);
        return new Vec3(offset.x, Math.max(offset.y, toFloor), offset.z);
    }

    @Override
    public void updatePosition(LivingEntity user) {
        if (entrance != null && !isLeftAlone(user)) {
            leaveEntrance(user);
        }
        if (entrance != null && isBeingRetracted()) {
            // The core marks every new Stand so until it has flown up to its user: this one goes there by the way below.
            stopRetraction();
        }
        super.updatePosition(user);
        if (entrance == null || ModStatusEffects.isStunned(this)) {
            return;
        }
        entranceTicks++;
        float way = Mth.clamp((float) (entranceTicks - GerEvolutionTimeline.REQUIEM_STAYS_TICKS)
                / GerEvolutionTimeline.REQUIEM_GOES_OVER_TICKS, 0.0F, 1.0F);
        float share = way * way * (3.0F - 2.0F * way);
        setPos(user.position().add(roundUser(entranceOffset(user, entrance), position().subtract(user.position()), share)));
        setYRot(Mth.rotLerp(share, entrance.yaw(), getYRot()));
        setXRot(getXRot() * share);
        if (way >= 1.0F) {
            entrance = null;
        }
    }

    // The straight way leads through the user when they have turned, or keep their Stand on the other side (the core
    // mirrors the usual place then): it goes round them by the shorter side, and stays on that side when they turn on.
    private Vec3 roundUser(Vec3 from, Vec3 to, float share) {
        double start = Math.atan2(from.x, from.z);
        float round = Mth.wrapDegrees((float) ((Math.atan2(to.x, to.z) - start) * Mth.RAD_TO_DEG));
        wayRound = share == 0.0F ? round : wayRound + Mth.wrapDegrees(round - wayRound);
        double angle = start + wayRound * share * Mth.DEG_TO_RAD;
        double distance = Mth.lerp(share, from.horizontalDistance(), to.horizontalDistance());
        return new Vec3(Math.sin(angle) * distance, Mth.lerp(share, from.y, to.y), Math.cos(angle) * distance);
    }

    // Not isFollowingUser(): a Stand that has just been summoned counts as called back for a tick.
    private boolean isLeftAlone(LivingEntity user) {
        return getCurStandAction() == null && LivingComponentAction.getCurEntityAction(user, PowerClass.STAND) == null
                && !isManuallyControlled() && followingUserIsEnabled() && !isArmsOnlyMode() && offsetFromUser.isIdle();
    }

    @Override
    public boolean onActionSet(@Nullable EntityActionInstance action) {
        LivingEntity user = getUser();
        if (action != null && entrance != null && user != null) {
            leaveEntrance(user);
        }
        if (action != null && level().isClientSide()) {
            // The Disabler keeps it for two ticks; the guard goes on after that, until another order ends it.
            guard = action instanceof GerDisablerAbility.DisablerAction && user != null && isAtItsUsersSide()
                    ? new GerDisablerGuard(tickCount, user.getYRot())
                    : null;
        }
        return super.onActionSet(action);
    }

    private boolean isAtItsUsersSide() {
        return !isManuallyControlled() && followingUserIsEnabled() && !isArmsOnlyMode();
    }

    /** Client: ticks since it went on guard for the Disabler, -1 when it is not on guard. */
    public float guardTime(float partialTick) {
        if (guard == null) {
            return -1.0F;
        }
        float age = Math.max(tickCount - guard.sinceTick() + partialTick, 0.0F);
        if (age >= GerDisablerGuard.OVER_TICKS || getUser() == null || !isAtItsUsersSide()) {
            guard = null;
            return -1.0F;
        }
        return age;
    }

    /** Client: from where it is to where it is drawn on guard, beside its user at their own partial tick. */
    public Vec3 guardShift(float partialTick, float usersPartialTick) {
        float age = guardTime(partialTick);
        LivingEntity user = getUser();
        if (age < 0.0F || user == null) {
            return Vec3.ZERO;
        }
        return drawnFeet(user, usersPartialTick)
                .add(guard.place().scale(offsetFromUser.horizontalScale(user)))
                .subtract(drawnFeet(this, partialTick))
                .scale(GerDisablerGuard.share(age));
    }

    private static Vec3 drawnFeet(Entity entity, float partialTick) {
        return new Vec3(
                Mth.lerp(partialTick, entity.xOld, entity.getX()),
                Mth.lerp(partialTick, entity.yOld, entity.getY()),
                Mth.lerp(partialTick, entity.zOld, entity.getZ()));
    }

    // Its usual place is behind the user's own eyes: there it would not be drawn on guard before them.
    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        return guardTime(1.0F) < 0.0F ? box : box.minmax(box.move(guardShift(1.0F, 1.0F)));
    }

    private void leaveEntrance(LivingEntity user) {
        entrance = null;
        if (!level().isClientSide()) {
            return;
        }
        // The core's glide to the place of an order starts from the place of an earlier tick: from here, not from the
        // usual place.
        Vec3 here = position().subtract(user.position()).scale(1.0D / offsetFromUser.horizontalScale(user))
                .yRot(user.getYRot() * Mth.DEG_TO_RAD);
        tickCount--;
        offsetFromUser.setOffset(here, StandOffsetFromUser.Rotations.HEAD, false);
        tickCount++;
        offsetFromUser.resetToIdle();
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        super.writeSpawnData(buffer);
        // Whoever comes to see it later finds it at its usual place.
        boolean comesIn = entrance != null && tickCount == 0;
        buffer.writeBoolean(comesIn);
        if (comesIn) {
            GerEvolutionEntrance.STREAM_CODEC.encode(buffer, entrance);
        }
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        super.readSpawnData(buffer);
        if (!buffer.readBoolean()) {
            return;
        }
        entrance = GerEvolutionEntrance.STREAM_CODEC.decode(buffer);
        tickCount = SETTLED_TICKS;
        nonIdlePoseTimeStamp = tickCount;
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    // The charged blast starts with a punch source, the ordinary one with a blast source.
    @Override
    public DamageSource blockBlastSource(DamageSource original) {
        return GerDamageTypes.retyped(level(), original, GerDamageTypes.REQUIEM_EXPLOSION);
    }

    @Override
    public boolean hurtWithStandAttack(
            Entity target, DamageSource source, float amount) {
        if (level().isClientSide()
                || GerUnavoidableDamage.staysOut(target)) {
            return super.hurtWithStandAttack(target, source, amount);
        }
        DamageSource requiem =
                GerDamageTypes.requiemOf(level(), source);
        boolean hurt = target instanceof LivingEntity living
                        && isStandAttackInvulnerable(living)
                ? hurtThroughStandInvulnerability(living, requiem, amount * damageMultiplier(requiem))
                : super.hurtWithStandAttack(target, requiem, amount);
        GerDamageTypes.copyBack(requiem, source);
        return hurt;
    }

    private static float damageMultiplier(DamageSource source) {
        return source instanceof DamageSourceModified modified
                        && modified.jojo_ripples$isFixedDamage()
                ? 1.0F
                : JojoModConfig.getCommonConfigInstance(false)
                        .standDamageMultiplier.get().floatValue();
    }

    // The core cuts a Stand hit inside the frames its last heavy hit left to nothing; what it does besides stays.
    private static boolean hurtThroughStandInvulnerability(
            LivingEntity target, DamageSource source, float amount) {
        if (source instanceof DamageSourceModified modified) {
            if (target instanceof StandEntity targetStand
                    && modified.jojo_ripples$breaksStandGuard()) {
                targetStand.breakStandBlocking(
                        StandStatFormulas.getGuardBreakTicks(
                                targetStand.getDurability()));
            }
            if (modified.jojo_ripples$isNonLethal()) {
                amount = Math.min(
                        amount,
                        Math.max(target.getHealth() - 0.0001F, 0.0F));
            }
        }
        return GerUnavoidableDamage.deal(target, source, amount);
    }
}
