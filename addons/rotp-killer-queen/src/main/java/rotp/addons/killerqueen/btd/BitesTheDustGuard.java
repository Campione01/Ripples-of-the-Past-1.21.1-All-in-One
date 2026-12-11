package rotp.addons.killerqueen.btd;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.init.ModDamageTypes;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenPhase1Spec;
import rotp.addons.killerqueen.entity.KillerQueenGuardEntity;
import rotp.addons.killerqueen.network.BtdFlightPayload;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server side of Killer Queen's guard of a host (DESIGN 3.18, owner G4): it comes out when a creature targets the
 * host or anyone tries to hurt it, blocks first, strikes back with punches, barrages and heavy punches only once ten
 * quiet ticks follow a block, keeps within 3 blocks of the host without ever driving it, and goes back in after 100
 * ticks with no threat.
 */
public final class BitesTheDustGuard {
    public static final int OUT_TICKS = 6;
    public static final int STRIKE_AFTER_BLOCK_TICKS = 10;
    public static final int BARRAGE_AFTER_TICKS = 20;
    public static final int HEAVY_EVERY_TICKS = 60;
    public static final int QUIET_TICKS = 100;
    /** How long Killer Queen stays out over its host after the world last hurt him (owner G7, D2). */
    public static final int SHIELD_TICKS = 30;
    public static final double FOLLOW_DISTANCE = 3.0D;
    public static final double REACH = 2.5D;
    public static final double TARGET_SCAN_RANGE = 16.0D;
    public static final int TARGET_SCAN_EVERY = 20;
    // the core's light, barrage and heavy hits for power 16, as 1.16's StandEntity attack damage scaled them
    public static final float PUNCH_DAMAGE = (float) (KillerQueenPhase1Spec.POWER * 0.25D);
    public static final float BARRAGE_DAMAGE = (float) (KillerQueenPhase1Spec.POWER * 0.0625D);
    public static final float HEAVY_DAMAGE = (float) (KillerQueenPhase1Spec.POWER * 0.5D);
    // speed 14: a hit every 3 ticks in a barrage, 1.16's rate for that speed
    public static final int BARRAGE_HIT_EVERY = 3;
    // far enough back that now - NEVER cannot overflow
    private static final long NEVER = Long.MIN_VALUE / 2;
    // a projectile that had all but stopped still flies back as an arrow loosed by hand
    public static final double MIN_THROW_SPEED = 1.0D;

    @Nullable
    private UUID guardUuid;
    @Nullable
    private UUID threatUuid;
    private long lastThreatTick = NEVER;
    private long lastBlockTick = NEVER;
    private long threatInReachSince = NEVER;
    private long lastHeavyTick = NEVER;
    private long lastStrikeTick = NEVER;
    private long shieldUntil = NEVER;
    private boolean alternate;
    private int scanCountdown = TARGET_SCAN_EVERY;

    @Nullable
    public KillerQueenGuardEntity entity(ServerLevel level) {
        if (guardUuid == null) {
            return null;
        }
        Entity entity = level.getEntity(guardUuid);
        return entity instanceof KillerQueenGuardEntity guard && guard.isAlive() ? guard : null;
    }

    public boolean isOut(ServerLevel level) {
        return entity(level) != null;
    }

    /** A creature or player tried to hurt the host: the attempt is already cancelled; the guard comes out and blocks. */
    public void onAttempt(LivingEntity host, @Nullable Entity source, UUID owner) {
        if (!(host.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        KillerQueenGuardEntity guard = comeOut(level, host, owner, source);
        if (guard == null) {
            return;
        }
        LivingEntity attacker = source instanceof LivingEntity living ? living : null;
        // owner G7 (D2): never the user, and never the host it guards
        if (attacker != null && !attacker.getUUID().equals(owner) && !attacker.getUUID().equals(host.getUUID())) {
            threatUuid = attacker.getUUID();
        }
        lastThreatTick = now;
        lastBlockTick = now;
        threatInReachSince = NEVER;
        if (source != null) {
            guard.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, source.getEyePosition());
        }
        guard.setGuardPose(KillerQueenGuardEntity.POSE_BLOCK);
    }

    /**
     * The world hurt the host (owner G7, D2): Killer Queen comes out over his body, as a Stand over its user, and blocks;
     * a threat already there keeps it at the host's side instead.
     */
    public void shield(LivingEntity host, UUID owner) {
        if (!(host.level() instanceof ServerLevel level)) {
            return;
        }
        KillerQueenGuardEntity guard = comeOut(level, host, owner, null);
        if (guard == null) {
            return;
        }
        shieldUntil = level.getGameTime() + SHIELD_TICKS;
        if (threat(level) == null) {
            overlap(host, guard);
            guard.setGuardPose(KillerQueenGuardEntity.POSE_BLOCK);
        }
    }

    /**
     * Whether Killer Queen can catch the projectile out of the air (owner G11): not a fishing hook, an ender pearl or a
     * bottle o' enchanting, and not a modded projectile that refuses the core's deflection.
     */
    public static boolean canThrowBack(Projectile projectile, @Nullable Entity by) {
        return !(projectile instanceof FishingHook)
                && !(projectile instanceof ThrownEnderpearl)
                && !(projectile instanceof ThrownExperienceBottle)
                && !(projectile instanceof ModdedProjectileEntity modded && !modded.canBeDeflected(by));
    }

    /**
     * Owner G11: Killer Queen comes out, catches a projectile shot at its host before it lands and throws it back at the
     * one who shot it. Afterwards it is Killer Queen's throw, as its strikes are: it hurts a player even where PvP is off
     * (owner G8).
     */
    public void throwBack(LivingEntity host, Projectile projectile, LivingEntity shooter, UUID owner) {
        if (!(host.level() instanceof ServerLevel level)) {
            return;
        }
        KillerQueenGuardEntity guard = comeOut(level, host, owner, shooter);
        deflect(projectile, guard, aimAt(projectile, shooter));
        if (guard == null) {
            return;
        }
        projectile.setOwner(guard);
        guard.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, shooter.getEyePosition());
        alternate = !alternate;
        guard.setGuardPose(alternate ? KillerQueenGuardEntity.POSE_PUNCH : KillerQueenGuardEntity.POSE_PUNCH2);
    }

    // the shooter's eyes, raised by what the projectile's own gravity takes off on the way
    private static Vec3 aimAt(Projectile projectile, LivingEntity shooter) {
        Vec3 eyes = shooter.getEyePosition();
        double ticks = eyes.distanceTo(projectile.position()) / throwSpeed(projectile);
        return eyes.add(0.0D, 0.5D * projectile.getGravity() * ticks * ticks, 0.0D);
    }

    private static double throwSpeed(Projectile projectile) {
        return Math.max(projectile.getDeltaMovement().length(), MIN_THROW_SPEED);
    }

    // The core's deflection (StandEntity.deflectSilverChariotProjectile, HamonProjectileShieldEntity) turned on the
    // shooter: the same speed, and a modded projectile told it was deflected, which draws its deflection. It is called
    // from the projectile's own hit check, so its own tick then moves it on.
    static void deflect(Projectile projectile, @Nullable Entity by, Vec3 toward) {
        Vec3 from = projectile.position();
        Vec3 motion = toward.subtract(from).normalize().scale(throwSpeed(projectile));
        projectile.setDeltaMovement(motion);
        projectile.hasImpulse = true;
        if (projectile instanceof ModdedProjectileEntity modded) {
            modded.setIsDeflected(motion, from);
        }
    }

    /**
     * The blast went off on him and he escaped it (an erase): the bomb was the answer to his blows, so the guard no
     * longer takes him for a threat. A new attempt on the host makes him one again.
     */
    public void release(UUID escaped) {
        if (escaped.equals(threatUuid)) {
            threatUuid = null;
            threatInReachSince = NEVER;
        }
    }

    /** A creature made the host its target. */
    public void onTargeted(LivingEntity host, LivingEntity hunter, UUID owner) {
        if (!(host.level() instanceof ServerLevel level) || hunter.getUUID().equals(owner)
                || hunter.getUUID().equals(host.getUUID())) {
            return;
        }
        if (comeOut(level, host, owner, hunter) == null) {
            return;
        }
        threatUuid = hunter.getUUID();
        lastThreatTick = level.getGameTime();
    }

    public void tick(LivingEntity host, UUID owner, @Nullable UUID pendingTrigger) {
        if (!(host.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        if (--scanCountdown <= 0) {
            scanCountdown = TARGET_SCAN_EVERY;
            for (Mob mob : level.getEntitiesOfClass(
                    Mob.class, host.getBoundingBox().inflate(TARGET_SCAN_RANGE),
                    mob -> mob.getTarget() == host)) {
                onTargeted(host, mob, owner);
            }
        }
        KillerQueenGuardEntity guard = entity(level);
        if (guard == null) {
            return;
        }
        LivingEntity threat = threat(level);
        if (threat != null && (!threat.isAlive() || threat.distanceTo(host) > TARGET_SCAN_RANGE)) {
            threat = null;
            threatUuid = null;
        }
        if (threat == null && now < shieldUntil) {
            overlap(host, guard);
            return;
        }
        if (threat == null && now - lastThreatTick >= QUIET_TICKS) {
            goIn(level, host, guard);
            return;
        }
        follow(host, guard, threat);
        int poseAge = guard.tickCount - guard.guardPoseStart();
        if (guard.guardPose() == KillerQueenGuardEntity.POSE_EMERGING && poseAge >= OUT_TICKS) {
            guard.setGuardPose(KillerQueenGuardEntity.POSE_IDLE);
        }
        // The pending trigger must survive the guard's defence until the burst.
        if (threat != null && threat.getUUID().equals(pendingTrigger)) {
            threatInReachSince = NEVER;
            guard.setGuardPose(KillerQueenGuardEntity.POSE_BLOCK);
            return;
        }
        if (threat == null || now - lastBlockTick < STRIKE_AFTER_BLOCK_TICKS) {
            return;
        }
        guard.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, threat.getEyePosition());
        if (guard.distanceTo(threat) > REACH || guard.distanceTo(host) > FOLLOW_DISTANCE) {
            threatInReachSince = NEVER;
            if (guard.guardPose() != KillerQueenGuardEntity.POSE_EMERGING) {
                guard.setGuardPose(KillerQueenGuardEntity.POSE_IDLE);
            }
            return;
        }
        lastThreatTick = now;
        if (threatInReachSince == NEVER) {
            threatInReachSince = now;
        }
        if (now - lastHeavyTick >= HEAVY_EVERY_TICKS && now - threatInReachSince >= BARRAGE_AFTER_TICKS) {
            lastHeavyTick = now;
            lastStrikeTick = now;
            guard.setGuardPose(KillerQueenGuardEntity.POSE_HEAVY_PUNCH);
            hit(level, guard, threat, owner, HEAVY_DAMAGE);
        } else if (now - threatInReachSince >= BARRAGE_AFTER_TICKS) {
            guard.setGuardPose(KillerQueenGuardEntity.POSE_BARRAGE);
            if (now - lastStrikeTick >= BARRAGE_HIT_EVERY) {
                lastStrikeTick = now;
                hit(level, guard, threat, owner, BARRAGE_DAMAGE);
            }
        } else if (now - lastStrikeTick >= STRIKE_AFTER_BLOCK_TICKS) {
            lastStrikeTick = now;
            alternate = !alternate;
            guard.setGuardPose(alternate
                    ? KillerQueenGuardEntity.POSE_PUNCH
                    : KillerQueenGuardEntity.POSE_PUNCH2);
            hit(level, guard, threat, owner, PUNCH_DAMAGE);
        }
    }

    public void discard(ServerLevel level) {
        KillerQueenGuardEntity guard = entity(level);
        if (guard != null) {
            guard.discard();
        }
        guardUuid = null;
        threatUuid = null;
        shieldUntil = NEVER;
    }

    @Nullable
    private LivingEntity threat(ServerLevel level) {
        return threatUuid != null && level.getEntity(threatUuid) instanceof LivingEntity living ? living : null;
    }

    @Nullable
    private KillerQueenGuardEntity comeOut(ServerLevel level, LivingEntity host, UUID owner, @Nullable Entity toward) {
        KillerQueenGuardEntity guard = entity(level);
        if (guard != null) {
            return guard;
        }
        guard = KillerQueenAddon.GUARD_ENTITY.get().create(level);
        if (guard == null) {
            return null;
        }
        Vec3 spot = guardSpot(host, toward);
        guard.moveTo(spot.x, spot.y, spot.z, host.getYRot(), 0.0F);
        guard.bind(host, owner);
        guard.setSkinId(BitesTheDustService.skinOf(level.getServer().getPlayerList().getPlayer(owner)));
        guard.setGuardPose(KillerQueenGuardEntity.POSE_EMERGING);
        if (!level.addFreshEntity(guard)) {
            return null;
        }
        guardUuid = guard.getUUID();
        PacketDistributor.sendToPlayersTrackingEntity(host,
                new BtdFlightPayload(BtdFlightPayload.GUARD_OUT, host.getId(), guard.getId(), OUT_TICKS));
        return guard;
    }

    private void goIn(ServerLevel level, LivingEntity host, KillerQueenGuardEntity guard) {
        PacketDistributor.sendToPlayersTrackingEntity(host,
                new BtdFlightPayload(BtdFlightPayload.GUARD_IN, guard.getId(), host.getId(), OUT_TICKS));
        guard.discard();
        guardUuid = null;
        threatUuid = null;
        shieldUntil = NEVER;
    }

    private static void overlap(LivingEntity host, KillerQueenGuardEntity guard) {
        guard.getNavigation().stop();
        guard.setDeltaMovement(Vec3.ZERO);
        guard.moveTo(host.getX(), host.getY(), host.getZ(), host.getYRot(), 0.0F);
        guard.setYBodyRot(host.yBodyRot);
        guard.setYHeadRot(host.getYHeadRot());
    }

    // the host is never driven: the guard is pulled along with it, so a fleeing host drags it off its strike; a threat
    // close to the host gets the guard between the two
    private static void follow(LivingEntity host, KillerQueenGuardEntity guard, @Nullable LivingEntity threat) {
        double distance = guard.distanceTo(host);
        if (distance > FOLLOW_DISTANCE + 2.0D || guard.level() != host.level()) {
            Vec3 spot = guardSpot(host, threat);
            guard.teleportTo(spot.x, spot.y, spot.z);
            guard.getNavigation().stop();
        } else if (threat != null && guard.distanceTo(threat) > REACH
                && threat.distanceTo(host) <= FOLLOW_DISTANCE + REACH) {
            Vec3 spot = guardSpot(host, threat);
            guard.getNavigation().moveTo(spot.x, spot.y, spot.z, 1.2D);
        } else if (distance > FOLLOW_DISTANCE) {
            guard.getNavigation().moveTo(host, 1.2D);
        } else {
            guard.getNavigation().stop();
        }
    }

    // one block from the host toward the threat, else at the host's side
    private static Vec3 guardSpot(LivingEntity host, @Nullable Entity toward) {
        Vec3 direction = toward != null
                ? new Vec3(toward.getX() - host.getX(), 0.0D, toward.getZ() - host.getZ())
                : Vec3.ZERO;
        if (direction.lengthSqr() < 1.0E-4D) {
            direction = host.getLookAngle().yRot((float) Math.PI / 2.0F);
        }
        direction = direction.normalize();
        return new Vec3(host.getX() + direction.x, host.getY(), host.getZ() + direction.z);
    }

    private static void hit(ServerLevel level, KillerQueenGuardEntity guard, LivingEntity threat, UUID ownerUuid,
            float damage) {
        Entity user = level.getServer().getPlayerList().getPlayer(ownerUuid);
        // owner G8: the guard's strikes hurt players even where PvP is off. ServerPlayer.hurt refuses a blow credited to
        // a player he cannot harm, so such a blow is credited to nobody, as the blast's are (BitesTheDustBlast)
        Entity owner = threat instanceof Player victim && user instanceof Player player && !victim.canHarmPlayer(player)
                ? null
                : user;
        DamageSource source = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolder(ModDamageTypes.STAND_ATTACK)
                .<DamageSource>map(holder -> new DamageSource(holder, guard, owner))
                .orElseGet(() -> level.damageSources().mobAttack(guard));
        threat.invulnerableTime = 0;
        threat.hurt(source, damage);
    }
}
