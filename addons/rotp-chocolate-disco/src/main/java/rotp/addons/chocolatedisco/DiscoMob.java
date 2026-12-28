package rotp.addons.chocolatedisco;

import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Fireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.chocolatedisco.hazard.HazardDrop;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.powersystem.standpower.StandPower;

/** The mob selects real coordinates and spends the same items as a player. */
public final class DiscoMob {
    private DiscoMob() {}

    public static void think(Mob mob, StandPower power, @Nullable LivingEntity target, boolean combat) {
        if (!(mob.level() instanceof ServerLevel level) || MobStandAI.think(mob) != MobStandAI.Think.PRESS) return;
        DiscoGrid grid = DiscoView.grid(mob);
        if (grid != null && grid.suppressed()) {
            StandCombatControl.disengage(mob);
            return;
        }
        // Before summoning, evaluate targets against the ordinary board.
        int width = grid == null ? DiscoGrid.width(mob) : grid.width();
        int rows = grid == null ? DiscoGrid.rows(mob) : grid.rows();
        LivingEntity enemy = combat && target != null && mayAttack(mob, target)
                ? GridSight.apparent(mob, target, DiscoGrid.sight(mob, 20)) : null;
        if (enemy != null) {
            boolean onBoard = fits(mob, enemy, width, rows);
            if (StandCombatControl.engage(mob, enemy, onBoard, true) == StandCombatControl.Decision.RETREAT
                    || !onBoard) enemy = null;
        }
        else {
            StandCombatControl.disengage(mob);
        }

        ItemStack held = HazardDrop.held(mob);
        boolean potion = held.is(Items.SPLASH_POTION) || held.is(Items.LINGERING_POTION);
        LivingEntity recipient = null;
        if (potion || enemy == null) {
            List<LivingEntity> allies = level.getEntitiesOfClass(LivingEntity.class,
                    mob.getBoundingBox().inflate(rows), ally -> ally != mob && ally.isAlive()
                            && allyOf(mob, ally) && fits(mob, ally, width, rows) && mob.hasLineOfSight(ally));
            if (potion) {
                recipient = allies.stream().filter(ally -> benefits(held, ally))
                        .min(Comparator.comparing((LivingEntity ally) -> CreatureBonds.relation(mob, ally) != Relation.OWNER)
                                .thenComparingDouble(ally -> ally.getHealth() / ally.getMaxHealth())).orElse(null);
            }
            if (recipient == null && enemy == null) {
                recipient = allies.stream().filter(ally -> threatened(mob, ally, rows))
                        .min(Comparator.comparingDouble((LivingEntity ally) -> mob.distanceToSqr(ally))).orElse(null);
            }
        }
        LivingEntity aim = recipient != null ? recipient : enemy;
        if (aim == null) return;
        if (!power.isSummoned()) {
            if (!MobStandAI.maySummon(mob, power) || !power.getPowerType().summon(mob, power)) return;
            grid = DiscoView.grid(mob);
        }
        if (grid == null || grid.suppressed()) return;
        boolean attack = recipient == null;
        boolean useHand = attack ? !held.isEmpty() && (!held.is(Items.WATER_BUCKET) || aim.isSensitiveToWater())
                && (!potion || harms(held, aim))
                : potion && benefits(held, aim);
        grid.directMob(aim, enemy, attack, useHand);
    }

    // The payload lands on the floor of the destination cell, which can lie far below an aim in the air.
    static boolean mayDrop(Mob mob, @Nullable LivingEntity enemy, boolean attack, Vec3 floor) {
        ItemStack held = HazardDrop.held(mob);
        if (attack) return clear(mob, floor, radius(held));
        AABB splash = new AABB(floor, floor.add(0, 3, 0)).inflate(radius(held));
        return mob.level().getEntitiesOfClass(LivingEntity.class, splash, e -> e.isAlive()
                && (friendly(mob, e) ? harms(held, e) : e == enemy && benefits(held, e))).isEmpty();
    }

    static Direction facing(Mob mob, LivingEntity target) {
        Vec3 delta = target.position().subtract(mob.position());
        return Direction.fromYRot(Math.toDegrees(Math.atan2(-delta.x, delta.z)));
    }

    private static boolean fits(Mob mob, LivingEntity target, int width, int rows) {
        var offset = target.blockPosition().subtract(mob.blockPosition());
        Direction forward = facing(mob, target);
        int row = offset.getX() * forward.getStepX() + offset.getZ() * forward.getStepZ();
        int column = offset.getX() * forward.getStepZ() - offset.getZ() * forward.getStepX();
        return row >= 0 && row < rows && Math.abs(column) <= width / 2;
    }

    private static boolean allyOf(Mob mob, LivingEntity other) {
        Relation relation = CreatureBonds.relation(mob, other);
        return relation == Relation.SELF || relation.isFriendly() || mob.isAlliedTo(other);
    }

    static boolean friendly(Mob mob, LivingEntity other) {
        return allyOf(mob, other) || CreatureBonds.isProtectedCreature(mob, other);
    }

    static boolean mayAttack(Mob mob, LivingEntity other) {
        return !friendly(mob, other) && !CreatureBonds.refusesTarget(mob, other)
                && MobStandAI.mayStandStrike(mob, other);
    }

    static boolean protectingGroup(Mob mob) {
        return CreatureBonds.isBonded(mob) || mob.getTeam() != null;
    }

    static boolean friendlyShot(Mob mob, Entity object) {
        return object instanceof Projectile shot && shot.getOwner() instanceof LivingEntity shooter
                && shooter != mob && friendly(mob, shooter);
    }

    private static boolean threatened(Mob mob, LivingEntity ally, int rows) {
        return !mob.level().getEntitiesOfClass(Projectile.class, ally.getBoundingBox().inflate(rows),
                shot -> !friendlyShot(mob, shot) && !DiscoGrid.redirected(shot)
                        && shot.getDeltaMovement().dot(ally.getBoundingBox().getCenter().subtract(shot.position())) > 0
                        && ally.getBoundingBox().inflate(shot.getBbWidth()).clip(shot.position(),
                                shot.position().add(shot.getDeltaMovement().normalize().scale(rows))).isPresent())
                .isEmpty();
    }

    // Healing and harming reverse on undead. A mixed harmful brew is never a support cast.
    private static boolean helps(MobEffectInstance effect, LivingEntity target) {
        if (effect.is(MobEffects.HEAL)) return !target.isInvertedHealAndHarm();
        if (effect.is(MobEffects.HARM)) return target.isInvertedHealAndHarm();
        return effect.getEffect().value().isBeneficial();
    }

    private static boolean benefits(ItemStack stack, LivingEntity target) {
        boolean useful = false;
        for (var effect : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            // Undead ignore regeneration and poison, so neither helps nor hurts them.
            if (!target.canBeAffected(effect)) continue;
            if (!helps(effect, target)) return false;
            if (effect.is(MobEffects.HEAL) || effect.is(MobEffects.HARM) || effect.is(MobEffects.REGENERATION)) {
                useful |= target.getHealth() < target.getMaxHealth();
            }
            else useful |= !target.hasEffect(effect.getEffect());
        }
        return useful && target.isAffectedByPotions();
    }

    private static boolean harms(ItemStack stack, LivingEntity target) {
        for (var effect : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            if (target.canBeAffected(effect) && !helps(effect, target)) return true;
        }
        return false;
    }

    private static double radius(ItemStack stack) {
        if (stack.is(Items.TNT) || BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("explosive")) return 8;
        if (stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION) || stack.is(Items.LAVA_BUCKET)) return 4;
        return 0.5;
    }

    static double radius(Entity object) {
        if (object instanceof PrimedTnt || object instanceof Fireball) return 8;
        return object instanceof ThrownPotion ? 4 : 0.5;
    }

    // Choose an empty column furthest from the protected group. The selected attack tile stays unchanged.
    static int dumpCell(Mob mob, DiscoGrid grid, Entity object) {
        double radius = radius(object);
        List<LivingEntity> nearby = mob.level().getEntitiesOfClass(LivingEntity.class,
                mob.getBoundingBox().inflate(Math.max(20, grid.rows() + radius)), LivingEntity::isAlive);
        List<LivingEntity> friends = nearby.stream().filter(e -> friendly(mob, e)).toList();
        int best = -1;
        double bestDistance = -1;
        for (int cell = 0; cell < grid.cells(); cell++) {
            Vec3 floor = grid.above(cell).add(0, -3, 0);
            AABB column = new AABB(floor, floor.add(0, 3, 0)).inflate(0.5, 0, 0.5);
            if (nearby.stream().anyMatch(e -> e.getBoundingBox().intersects(column))) continue;
            double distance = friends.stream().mapToDouble(e -> e.distanceToSqr(floor)).min().orElse(0);
            if (distance > bestDistance && distance > radius * radius) {
                bestDistance = distance;
                best = cell;
            }
        }
        return best;
    }

    static boolean clear(Mob mob, Vec3 exit, double radius) {
        AABB area = new AABB(exit, exit.add(0, 3, 0)).inflate(radius);
        return mob.level().getEntitiesOfClass(LivingEntity.class, area, e -> e.isAlive() && friendly(mob, e)).isEmpty();
    }
}
