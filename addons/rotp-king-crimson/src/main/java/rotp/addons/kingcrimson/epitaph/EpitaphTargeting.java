package rotp.addons.kingcrimson.epitaph;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.replay.EpitaphProtectedItems;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxGuards;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.time.TimeImmunities;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;

/**
 * Who a press of Epitaph predicts (the owner, 2026-11-07): the creatures that are hunting the user, and the one
 * entity under his crosshair, whatever it is; with each of them what it rides and what rides it, and the projectiles
 * it has in flight. Nothing else. The crosshair entity is always in; the hunters are taken nearest first up to the cap.
 */
public final class EpitaphTargeting {
    /** How near a creature is one the target minds, follows, flees or falls upon: as far as most of them sense each other. */
    private static final double COMPANY_BLOCKS = 16.0D;

    private EpitaphTargeting() {}

    /** The entity under the user's crosshair: what the core's aim holds, else the first thing on his line of sight. */
    @Nullable
    public static Entity crosshair(Player user, double reach) {
        ActionTarget aim = LivingComponentAction.getAimTarget(user);
        Entity aimed = aim.getType() == ActionTarget.TargetType.ENTITY ? aim.getEntity() : null;
        if (aimed != null && TargetContacts.owner(aimed) != aimed) {
            return null;
        }
        if (aimed == null || aimed.isRemoved()) {
            aimed = sighted(user, reach);
        }
        // A Stand stands for its user.
        if (aimed instanceof StandEntity stand) {
            aimed = stand.getUser();
        }
        // What a player rides stands for him too: the two are one target (the owner, 2026-11-11).
        if (aimed != null && !(aimed instanceof Player)) {
            for (Entity rider : aimed.getPassengers()) {
                if (rider instanceof Player && rider != user) {
                    aimed = rider;
                    break;
                }
            }
        }
        return aimed == null || aimed == user || aimed.isRemoved() || SandboxGuards.denied(aimed.getType()) ? null : aimed;
    }

    @Nullable
    private static Entity sighted(Player user, double reach) {
        Level level = user.level();
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 from = looker.getEyePosition();
        Vec3 along = looker.getLookAngle().scale(reach);
        HitResult wall = level.clip(new ClipContext(from, from.add(along), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
        Vec3 to = wall.getType() == HitResult.Type.MISS ? from.add(along) : wall.getLocation();
        StandEntity own = ownStand(user);
        Entity nearest = null;
        double nearestSqr = Double.MAX_VALUE;
        for (Entity entity : level.getEntities(user, looker.getBoundingBox().expandTowards(along).inflate(1.5D),
                entity -> entity != own && TargetContacts.owner(entity) == entity && !entity.isSpectator()
                        && !PerceptionBlockers.isBlocked(user, entity))) {
            AABB box = entity.getBoundingBox().inflate(Math.max(0.3D, entity.getPickRadius()));
            Optional<Vec3> hit = box.contains(from) ? Optional.of(from) : box.clip(from, to);
            if (hit.isPresent() && hit.get().distanceToSqr(from) < nearestSqr) {
                nearestSqr = hit.get().distanceToSqr(from);
                nearest = entity;
            }
        }
        return nearest;
    }

    /**
     * Whether what is under the crosshair is a player a press will foresee: such a press costs more. Not one who is dead
     * or only watches, whom another prediction holds, or the fake player of a mod. One who rides is foreseen with what
     * he rides, as one target at one cost (the owner, 2026-11-11).
     * Asked by the press on the server and, for what the HUD shows, on the client: one check, with what each side knows.
     */
    public static boolean isPlayerTarget(@Nullable Entity crosshair) {
        return crosshair instanceof Player player && !(player instanceof FakePlayer) && player.isAlive()
                && !player.isSpectator() && predictable(player);
    }

    /** The roots of a prediction of this user, the crosshair entity first; the user himself is not among them. */
    public static List<Entity> select(ServerPlayer user, @Nullable Entity crosshair, double radius, int maxTargets) {
        ServerLevel level = user.serverLevel();
        StandEntity own = ownStand(user);
        boolean slowsTargets = EpitaphSessions.isAlone(user.server);
        List<Entity> targets = new ArrayList<>();
        if (crosshair != null && crosshair != user && crosshair != own && predictable(crosshair, user, slowsTargets)
                && (!(crosshair instanceof Player) || isPlayerTarget(crosshair))) {
            targets.add(crosshair);
        }
        List<Mob> hunters = level.getEntitiesOfClass(Mob.class, user.getBoundingBox().inflate(radius),
                mob -> mob != crosshair && mob.isAlive() && predictable(mob, user, slowsTargets)
                        && hunts(mob, user, own) && mob.distanceToSqr(user) <= radius * radius);
        hunters.sort(Comparator.comparingDouble(mob -> mob.distanceToSqr(user)));
        for (Mob hunter : hunters) {
            if (targets.size() >= maxTargets) {
                break;
            }
            targets.add(hunter);
        }
        Set<Entity> roots = new LinkedHashSet<>();
        for (Entity target : targets) {
            // What it rides and what rides it, as one group; a player among them is predicted only as a target.
            target.getRootVehicle().getSelfAndPassengers()
                    .filter(member -> member == target
                            || !(member instanceof Player) && predictable(member, user, slowsTargets))
                    .forEach(roots::add);
        }
        for (Projectile shot : level.getEntitiesOfClass(Projectile.class, user.getBoundingBox().inflate(radius),
                shot -> predictable(shot, user, slowsTargets) && shot.getOwner() != null
                        && targets.contains(shot.getOwner()))) {
            roots.add(shot);
        }
        roots.remove(user);
        return new ArrayList<>(roots);
    }

    /**
     * The roots of a press of the manga form (revision 3, R6; EP3-14): at most {@code maxTargets} independent targets in
     * all, the crosshair entity first among them. Then, nearest first, what hunts the user and the players hostile to him
     * (§11.11 P2), ranked together; then shots in flight whose path passes by him, each with its living maker (a shot and
     * its maker take a slot each, so that the shot keeps its maker's identity in the room; a shot whose maker cannot be
     * taken too is left out, one of nobody's is taken alone); then the creatures that would attack him: hostile or angry
     * at him, within their own follow range of him and seeing him, ranged ones first. Each target with what it rides and
     * what rides it; the shots of the targets in flight, up to as many as the targets.
     * <p>
     * One under the crosshair that is foreseen for its own sake ({@link #aimedAt}) is lived among those it deals with, for a
     * room holds nobody else: whom it is set on, before those who only would attack the user, and last, in the places that
     * are left, whoever is set on it and the creatures about it, the nearest first.
     */
    public static List<Entity> selectClip(ServerPlayer user, @Nullable Entity crosshair, double radius, int maxTargets) {
        return selectClip(user, crosshair, radius, maxTargets, true);
    }

    /**
     * The same, with or without the other players. The prediction that comes ahead of a fate takes none (UF4-CK-D02): the
     * mind the room gives a player hostile to him is a guess, and in the room it struck him down before his node, which
     * then had nobody to come to. What hunts him and what flies at him are taken as for the press.
     */
    public static List<Entity> selectClip(ServerPlayer user, @Nullable Entity crosshair, double radius, int maxTargets,
            boolean players) {
        ServerLevel level = user.serverLevel();
        StandEntity own = ownStand(user);
        Set<Entity> targets = new LinkedHashSet<>();
        if (crosshair != null && crosshair != user && crosshair != own && predictable(crosshair, true)
                && (!(crosshair instanceof Player) || isPlayerTarget(crosshair))) {
            targets.add(crosshair);
        }
        AABB around = user.getBoundingBox().inflate(radius);
        double reach = radius * radius;
        List<Entity> foes = new ArrayList<>(level.getEntitiesOfClass(Mob.class, around, mob -> mob.isAlive()
                && predictable(mob, true) && hunts(mob, user, own) && mob.distanceToSqr(user) <= reach));
        for (ServerPlayer player : players ? rotp.addons.kingcrimson.epitaph.human.PlayerHostility.hostileTo(user, radius)
                : List.<ServerPlayer>of()) {
            if (isPlayerTarget(player) && !TimeImmunities.exemptFromSlow(player)) {
                foes.add(player);
            }
        }
        foes.sort(Comparator.comparingDouble(foe -> foe.distanceToSqr(user)));
        for (Entity foe : foes) {
            if (targets.size() >= maxTargets) {
                break;
            }
            targets.add(foe);
        }
        List<Projectile> passing = level.getEntitiesOfClass(Projectile.class, around,
                shot -> predictable(shot, true) && passesBy(shot, user));
        passing.sort(Comparator.comparingDouble(shot -> shot.distanceToSqr(user)));
        for (Projectile shot : passing) {
            Entity maker = shot.getOwner();
            boolean known = maker == null || targets.contains(maker);
            boolean takeable = maker instanceof LivingEntity living && living.isAlive() && predictable(living, true)
                    && (!(living instanceof Player) || players && isPlayerTarget(living)) && living != user;
            int slots = 1 + (known ? 0 : 1);
            if (targets.size() + slots > maxTargets || !known && !takeable) {
                continue;
            }
            targets.add(shot);
            if (!known) {
                targets.add(maker);
            }
        }
        LivingEntity aimed = aimedAt(user, crosshair, targets);
        LivingEntity prey = aimed == null ? null : setOn(aimed);
        if (prey != null && prey != user && targets.size() < maxTargets && prey.isAlive() && prey.level() == level
                && predictable(prey, true) && (!(prey instanceof Player) || players && isPlayerTarget(prey))) {
            targets.add(prey);
        }
        if (targets.size() < maxTargets) {
            List<Mob> wouldBe = level.getEntitiesOfClass(Mob.class, around, mob -> !targets.contains(mob) && mob.isAlive()
                    && predictable(mob, true) && wouldAttack(mob, user));
            wouldBe.sort(Comparator.comparing((Mob mob) -> !ranged(mob)).thenComparingDouble(mob -> mob.distanceToSqr(user)));
            for (Mob mob : wouldBe) {
                if (targets.size() >= maxTargets) {
                    break;
                }
                targets.add(mob);
            }
        }
        if (aimed != null && targets.size() < maxTargets) {
            List<Mob> about = level.getEntitiesOfClass(Mob.class, around, mob -> !targets.contains(mob) && mob.isAlive()
                    && predictable(mob, true) && mob.getRootVehicle() != user.getRootVehicle()
                    && (setOn(mob) == aimed || mob.distanceToSqr(aimed) <= COMPANY_BLOCKS * COMPANY_BLOCKS));
            about.sort(Comparator.comparing((Mob mob) -> setOn(mob) != aimed).thenComparingDouble(mob -> mob.distanceToSqr(aimed)));
            for (Mob mob : about) {
                if (targets.size() >= maxTargets) {
                    break;
                }
                targets.add(mob);
            }
        }
        Set<Entity> roots = new LinkedHashSet<>();
        for (Entity target : targets) {
            target.getRootVehicle().getSelfAndPassengers()
                    .filter(member -> member == target || !(member instanceof Player) && predictable(member, true))
                    .forEach(roots::add);
        }
        int extra = 0;
        for (Projectile shot : level.getEntitiesOfClass(Projectile.class, around,
                shot -> predictable(shot, true) && shot.getOwner() != null && targets.contains(shot.getOwner()) && !targets.contains(shot))) {
            if (extra++ >= maxTargets) {
                break;
            }
            roots.add(shot);
        }
        roots.remove(user);
        return new ArrayList<>(roots);
    }

    /**
     * The creature or the player a press of the manga form foresees for its own sake: the one under the crosshair, when it is
     * among those the press takes. Null for a thing, and for what the user rides, which goes where they steer it.
     */
    @Nullable
    static LivingEntity aimedAt(ServerPlayer user, @Nullable Entity crosshair, Collection<Entity> taken) {
        return crosshair instanceof LivingEntity living && !(living instanceof ArmorStand) && taken.contains(living)
                && living.getRootVehicle() != user.getRootVehicle() ? living : null;
    }

    /**
     * All aboard with a user who rides, what carries them included, each that can be foreseen: a press of the manga form lives
     * them with the user. What cannot be foreseen (a Stand, a kind that is denied) is left out, and the user keeps the seat.
     */
    static List<Entity> aboardWith(ServerPlayer user) {
        return user.getRootVehicle().getSelfAndPassengers().filter(member -> member != user && predictable(member, true)
                && (!(member instanceof Player) || isPlayerTarget(member))).toList();
    }

    // Whom a creature is set on, the user for one set on their Stand; null for nobody.
    @Nullable
    private static LivingEntity setOn(LivingEntity creature) {
        LivingEntity foe = SandboxRoom.targetOf(creature);
        return foe instanceof StandEntity stand ? stand.getUser() : foe;
    }

    /** A shot whose path over the next two seconds, flown on as it flies, passes within two blocks of him. */
    static boolean passesBy(Projectile shot, Player user) {
        if (shot.getOwner() == user || shot.getDeltaMovement().lengthSqr() < 1.0E-4D) {
            return false;
        }
        AABB near = user.getBoundingBox().inflate(2.0D);
        Vec3 at = shot.position();
        Vec3 speed = shot.getDeltaMovement();
        for (int tick = 0; tick <= 40; tick++) {
            if (near.contains(at)) {
                return true;
            }
            at = at.add(speed);
            speed = speed.scale(0.99D).subtract(0.0D, shot.getGravity(), 0.0D);
        }
        return false;
    }

    /**
     * A creature that would attack him: hostile, or angry at him, near enough for its own follow range (no creature
     * targets farther) and seeing him now (its target goals need that too).
     */
    public static boolean wouldAttack(Mob mob, ServerPlayer user) {
        boolean hostile = mob instanceof net.minecraft.world.entity.monster.Enemy
                || mob instanceof net.minecraft.world.entity.NeutralMob neutral && neutral.isAngryAt(user);
        if (!hostile) {
            return false;
        }
        double follow = mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE);
        return mob.distanceToSqr(user) <= follow * follow && mob.hasLineOfSight(user);
    }

    private static boolean ranged(Mob mob) {
        return mob instanceof net.minecraft.world.entity.monster.RangedAttackMob
                || mob instanceof net.minecraft.world.entity.monster.CrossbowAttackMob
                || mob.getMainHandItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
    }

    /**
     * The roots of a vision of fate (DESIGN D.2): each player of the cluster with what he rides and what rides it, the
     * nearest creatures within the radius of any of them up to the cap with their own groups, and the projectiles any of
     * these has in flight. A player whose group cannot be foreseen is left out of it, as a user who rides such a thing is.
     */
    public static List<Entity> cluster(List<ServerPlayer> players, double radius, int maxCreatures) {
        Set<Entity> roots = new LinkedHashSet<>();
        AABB around = null;
        for (ServerPlayer player : players) {
            List<Entity> group = player.isPassenger() ? groupOf(player) : predictable(player) ? List.of(player) : List.of();
            roots.addAll(group);
            AABB near = player.getBoundingBox().inflate(radius);
            around = around == null ? near : around.minmax(near);
        }
        if (around == null) {
            return List.of();
        }
        ServerLevel level = players.get(0).serverLevel();
        double reach = radius * radius;
        List<Mob> near = level.getEntitiesOfClass(Mob.class, around, mob -> mob.isAlive() && !roots.contains(mob) && predictable(mob)
                && nearest(mob, players) <= reach);
        near.sort(Comparator.comparingDouble(mob -> nearest(mob, players)));
        int taken = 0;
        for (Mob mob : near) {
            if (taken >= maxCreatures) {
                break;
            }
            if (roots.contains(mob)) {
                continue;
            }
            // What it rides and what rides it, as one group; a player among them is foreseen only as one of the cluster.
            List<Entity> group = mob.getRootVehicle().getSelfAndPassengers().filter(member -> !(member instanceof Player)).toList();
            if (group.stream().allMatch(member -> member == mob || predictable(member))) {
                roots.addAll(group);
                taken++;
            }
        }
        for (Projectile shot : level.getEntitiesOfClass(Projectile.class, around,
                shot -> predictable(shot) && shot.getOwner() != null && roots.contains(shot.getOwner()))) {
            roots.add(shot);
        }
        return new ArrayList<>(roots);
    }

    private static double nearest(Entity entity, List<ServerPlayer> players) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer player : players) {
            best = Math.min(best, entity.distanceToSqr(player));
        }
        return best;
    }

    /**
     * A player who rides with all he rides with, as one group: what he rides, what that rides, and whoever else sits
     * there and is no player. Empty when one of them cannot be foreseen: then he is not foreseen either.
     */
    public static List<Entity> groupOf(ServerPlayer rider) {
        List<Entity> group = new ArrayList<>();
        for (Entity member : rider.getRootVehicle().getSelfAndPassengers().toList()) {
            if (member == rider) {
                group.add(member);
            } else if (!(member instanceof Player)) {
                if (!predictable(member)) {
                    return List.of();
                }
                group.add(member);
            }
        }
        return group;
    }

    private static boolean predictable(Entity entity) {
        return TargetContacts.owner(entity) == entity && !entity.isRemoved() && !(entity instanceof StandEntity)
                && !SandboxGuards.denied(entity.getType())
                && !EpitaphProtectedItems.protectsDrop(entity) && !EpitaphSessions.holds(entity);
    }

    private static boolean predictable(Entity entity, boolean respectsSlowImmunity) {
        return predictable(entity) && (!respectsSlowImmunity || !TimeImmunities.exemptFromSlow(entity));
    }

    private static boolean predictable(Entity entity, ServerPlayer user, boolean slowsTargets) {
        return predictable(entity, slowsTargets) && (slowsTargets || !isExempt(entity, user));
    }

    /** Whether a rule of the core keeps this entity out of a prediction of this user that walks whom it foresees. */
    static boolean isExempt(Entity entity, ServerPlayer user) {
        return TimeImmunities.exemptFromRewind(entity, entity.level().getGameTime(), EpitaphPredictions.rewinder(user));
    }

    private static boolean hunts(Mob mob, ServerPlayer user, @Nullable StandEntity own) {
        LivingEntity target = mob.getTarget();
        if (target != null && (target == user || target == own)) {
            return true;
        }
        var memories = mob.getBrain().getMemories();
        Optional<? extends ExpirableValue<?>> attacked = memories.get(MemoryModuleType.ATTACK_TARGET);
        if (attacked != null && attacked.isPresent() && (attacked.get().getValue() == user || attacked.get().getValue() == own)) {
            return true;
        }
        Optional<? extends ExpirableValue<?>> angry = memories.get(MemoryModuleType.ANGRY_AT);
        return angry != null && angry.isPresent() && user.getUUID().equals(angry.get().getValue());
    }

    @Nullable
    private static StandEntity ownStand(Player user) {
        StandPower power = StandPower.get(user);
        return power != null ? power.getSummonedStandEntity() : null;
    }
}
