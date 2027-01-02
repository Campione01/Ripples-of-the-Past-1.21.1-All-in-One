package rotp.addons.tog;

import rotp.core.api.entity.TargetContact;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.interplay.Elements;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tog.TowerOfGrayAbility.Move;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModDamageTypes;
import rotp.core.network.s2c.TrAbilityUsePacket;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.util.functions.DamageUtil;

public final class TowerOfGrayEntity extends StandEntity {
    private static final double TRAVEL_SPEED = 1.8;
    private static final int TRAVEL_TICKS = 10;
    private static final double CONTACT_DISTANCE_SQ = 2.5;
    private static final double ORBIT_RADIUS = 2.5;
    private static final int ORBIT_TICKS = 30;
    private static final double ORBIT_STEP = Math.PI * 2 / ORBIT_TICKS;
    static final double DODGE_BLOCKS = 3;
    private static final int DODGE_TICKS = 2;

    @Nullable private Entity pursuitTarget;
    private int flyTicks;
    private Vec3 flyDirection = Vec3.ZERO;
    private int orbitTicks;
    private double orbitAngle;
    private int dashTicks;
    private Vec3 dashDirection = Vec3.ZERO;
    private float dashDamage;
    private int dodgeTicks;
    private Vec3 dodgeStep = Vec3.ZERO;

    public TowerOfGrayEntity(EntityType<? extends TowerOfGrayEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean canHoldItems() {
        return false;
    }

    private double travelSpeed(double speed) {
        return speed * StandUserSize.of(this).movementSpeedScale();
    }

    private double moveSize(double blocks) {
        return blocks * StandUserSize.of(this).moveSizeScale();
    }

    void beginMove(Move move) {
        LivingEntity user = getUser();
        if (user == null) {
            return;
        }
        dodgeTicks = 0;
        switch (move) {
            case DASH -> aimedDash(user, 20, TRAVEL_SPEED);
            case GRAY_STINGER -> {
                dashDamage = 8;
                aimedDash(user, 30, 3.2);
            }
            case QUICK_REPOSITION -> startDash(directionTo(user), TRAVEL_SPEED);
            case FLY -> {
                dashTicks = 0;
                pursuitTarget = null;
                flyDirection = ActionTargetRange.standLooker(this, user).getLookAngle().normalize();
                flyTicks = TRAVEL_TICKS;
                velocity(flyDirection.scale(travelSpeed(TRAVEL_SPEED)));
            }
            case GRAY_SWARM -> startSwarm(user);
            case NEEDLE_PURSUIT, DODGE -> { }
        }
    }

    /**
     * A dart of {@link #DODGE_BLOCKS} along the movement keys held as Dodge was pressed, to either side without one. The
     * donor's single push of 0.0375 moved it less than a block.
     *
     * @param forward 1 forward, -1 back
     * @param left    1 left, -1 right
     */
    void dodge(int forward, int left) {
        LivingEntity user = getUser();
        if (user == null) {
            return;
        }
        if (forward == 0 && left == 0) {
            left = getRandom().nextBoolean() ? 1 : -1;
        }
        float yaw = isManuallyControlled() ? getYRot() : user.getYRot();
        dodgeStep = new Vec3(left, 0, forward).normalize().yRot(-yaw * Mth.DEG_TO_RAD)
                .scale(travelSpeed(DODGE_BLOCKS / DODGE_TICKS));
        dodgeTicks = DODGE_TICKS;
        velocity(dodgeStep);
    }

    void pursue(@Nullable Entity target) {
        dodgeTicks = 0;
        Entity body = target != null ? TargetContacts.owner(target) : null;
        pursuitTarget = body instanceof LivingEntity && body != this && body != getUser() ? target : null;
        if (pursuitTarget != null) {
            velocity(directionTo(pursuitTarget).scale(travelSpeed(TRAVEL_SPEED)));
        }
    }

    boolean isPursuing(@Nullable Entity contact) {
        if (contact == null || contact != pursuitTarget || !contact.isAlive() || contact.level() != level()) {
            return false;
        }
        Entity body = TargetContacts.owner(contact);
        return body.isAlive() && body.level() == level()
                && (body == contact || TargetContacts.byId(level(), contact.getId()) == contact);
    }

    void onStandNullification(StandNullificationEvent.Others event) {
        if (event.isInRange(getUser())) {
            EntityActionInstance action = getCurStandAction();
            boolean hasMove = action != null && !action.isOver() && action.ability instanceof TowerOfGrayAbility;
            if (hasMove) {
                interruptMove(action);
            }
            if (hasMove || pursuitTarget != null || flyTicks > 0 || orbitTicks > 0 || dashTicks > 0 || dodgeTicks > 0) {
                dodgeTicks = 0;
                pursuitTarget = null;
                flyTicks = 0;
                orbitTicks = 0;
                dashTicks = 0;
                velocity(Vec3.ZERO);
            }
            dashDamage = 0;
        } else if (pursuitTarget != null && event.isInRange(TargetContacts.owner(pursuitTarget))) {
            EntityActionInstance action = getCurStandAction();
            if (action != null && !action.isOver() && action.ability instanceof TowerOfGrayAbility move
                    && move.isNeedlePursuit()) {
                interruptMove(action);
            }
            pursuitTarget = null;
            velocity(Vec3.ZERO);
        }
    }

    private static void interruptMove(EntityActionInstance action) {
        action.forceStop();
        action.syncPhaseChanges();
        revokeHeldInput(action);
    }

    private static void revokeHeldInput(EntityActionInstance action) {
        LivingEntity user = action.getPowerUser();
        if (user == null || user.level().isClientSide()) {
            return;
        }
        var input = user.getExistingData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT).orElse(null);
        if (input == null) {
            return;
        }
        // Drop only this action's hold, without running the release that can fire Needle Pursuit.
        var holds = input.heldKeys.values().iterator();
        while (holds.hasNext()) {
            var hold = holds.next();
            if (hold.action == action) {
                holds.remove();
                if (hold.generation > 0L) {
                    PacketDistributor.sendToPlayersTrackingEntityAndSelf(user,
                            TrAbilityUsePacket.releaseHold(user.getId(), hold.keyId, hold.generation));
                }
            }
        }
    }

    private void aimedDash(LivingEntity user, int blocks, double speed) {
        double reach = blocks * StandUserSize.of(this).rangeScale();
        LivingEntity looker = ActionTargetRange.standLooker(this, user);
        Vec3 eye = looker.getEyePosition();
        Vec3 look = looker.getLookAngle().normalize();
        Vec3 ray = look.scale(reach);
        Vec3 end = eye.add(ray);
        AABB search = looker.getBoundingBox().expandTowards(ray).inflate(1);
        // The donor chooses by hit position on this eye ray, not by entity-centre distance or the HUD target.
        Vec3 direction = TargetContacts.projectileRay(level(), user, eye, end, search, 0.3,
                (contact, body) -> body instanceof LivingEntity && body != this && body.isAlive())
                .filter(hit -> hit.distanceSq() < reach * reach)
                .map(hit -> directionTo(hit.contact())).orElse(look);
        startDash(direction, speed);
    }

    private void startDash(Vec3 direction, double speed) {
        flyTicks = 0;
        pursuitTarget = null;
        dashDirection = direction;
        dashTicks = TRAVEL_TICKS;
        velocity(direction.scale(travelSpeed(speed)));
    }

    private void startSwarm(LivingEntity user) {
        for (var hit : TargetContacts.partContacts(level(), user.getBoundingBox().inflate(moveSize(ORBIT_RADIUS)),
                user.position(), (contact, body) -> body instanceof LivingEntity && body != user && body != this)) {
            Elements.hurtAs(hit.contact(), DamageTypes.GENERIC, 4, user, this);
        }
        Vec3 rel = position().subtract(user.position());
        orbitAngle = Math.atan2(rel.z, rel.x);
        orbitTicks = ORBIT_TICKS;
        Vec3 horizontal = new Vec3(rel.x, 0, rel.z);
        if (horizontal.lengthSqr() < 1.0E-6) {
            horizontal = new Vec3(1, 0, 0);
        }
        velocity(new Vec3(-horizontal.z, 0, horizontal.x).normalize().scale(0.3));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server) || isRemoved()) {
            return;
        }
        if (dodgeTicks > 0) {
            velocity(--dodgeTicks > 0 ? dodgeStep : Vec3.ZERO);
            return;
        }
        if (pursuitTarget != null) {
            if (!isPursuing(pursuitTarget)) {
                pursuitTarget = null;
                setDeltaMovement(Vec3.ZERO);
            }
            else if (getCurStandAction() != null && getCurStandAction().getPhase() == ActionPhase.PERFORM
                    && distanceToSqr(pursuitTarget) <= CONTACT_DISTANCE_SQ * Mth.square(moveSize(1))) {
                hitWithNeedle(server, pursuitTarget, (float) Math.max(1, getAttackDamage()));
            }
            else {
                velocity(directionTo(pursuitTarget).scale(travelSpeed(TRAVEL_SPEED)));
            }
            return;
        }
        if (flyTicks > 0) {
            --flyTicks;
            velocity(flyDirection.scale(travelSpeed(TRAVEL_SPEED)));
            return;
        }
        if (orbitTicks > 0) {
            --orbitTicks;
            tickSwarm();
            return;
        }
        if (dashTicks > 0) {
            --dashTicks;
            velocity(dashDirection.scale(travelSpeed(TRAVEL_SPEED)));
            for (var hit : nearbyTargets(CONTACT_DISTANCE_SQ * Mth.square(moveSize(1)))) {
                hitWithNeedle(server, hit.contact(), (float) Math.max(1, dashDamage > 0 ? dashDamage : getAttackDamage()));
                dashTicks = 0;
                // Stinger's override survives a miss and is consumed by the first later dash collision.
                dashDamage = 0;
                return;
            }
        }
    }

    private void tickSwarm() {
        LivingEntity user = getUser();
        if (user == null) {
            return;
        }
        orbitAngle += ORBIT_STEP;
        double radius = moveSize(ORBIT_RADIUS);
        Vec3 point = centre(user).add(Math.cos(orbitAngle) * radius, 0, Math.sin(orbitAngle) * radius);
        velocity(point.subtract(position()).normalize().scale(Math.max(0.01, radius * ORBIT_STEP)));
        for (var hit : nearbyTargets(Mth.square(moveSize(ORBIT_RADIUS + 1.5)))) {
            Elements.hurtAs(hit.contact(), DamageTypes.GENERIC, 1, user, this);
        }
    }

    private Iterable<TargetContact> nearbyTargets(double distanceSq) {
        return TargetContacts.partContacts(level(), getBoundingBox().inflate(moveSize(1.15)), position(),
                (contact, body) -> body instanceof LivingEntity && body != this && body != getUser()
                        && body.isAlive() && distanceToSqr(contact) <= distanceSq);
    }

    private void hitWithNeedle(ServerLevel server, Entity contact, float amount) {
        LivingEntity target = (LivingEntity) TargetContacts.owner(contact);
        DamageSource source = DamageUtil.make(server, ModDamageTypes.STAND_ATTACK, this);
        if (source instanceof DamageSourceModified modified) {
            modified.jojo_ripples$setStandPower(getUserPower());
        }
        // The legacy attack called hurtTarget directly, not the main-punch shield or Stand-combo cooldown path.
        float multiplier = JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue();
        if (DamageUtil.hurtThroughInvulTicks(contact, source, amount * multiplier)) {
            LivingEntity user = getUser();
            if (user != null) {
                if (user instanceof Player player) {
                    target.setLastHurtByPlayer(player);
                }
                LivingEntity aggro = isFollowingUser() || target.hasLineOfSight(user) ? user
                        : StandUtil.isEntityStandUser(target) ? this : null;
                if (aggro != null) {
                    target.setLastHurtByMob(aggro);
                }
            }
            EnchantmentHelper.doPostAttackEffects(server, target, source);
        }
    }

    private Vec3 directionTo(Entity target) {
        return centre(target).subtract(position()).normalize();
    }

    private static Vec3 centre(Entity entity) {
        return entity.position().add(0, entity.getBbHeight() * 0.5, 0);
    }

    private void velocity(Vec3 delta) {
        setDeltaMovement(delta);
        hasImpulse = true;
        hurtMarked = true;
    }
}
