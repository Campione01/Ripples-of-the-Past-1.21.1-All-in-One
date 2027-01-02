package rotp.addons.scarymonsters.attack;

import java.lang.reflect.Method;
import java.util.List;

import javax.annotation.Nullable;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class RangedCounter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TagKey<DamageType> CONVERTIBLE = damageTag("counter_convertible");
    private static final TagKey<DamageType> BULLET = damageTag("counter_bullet");
    private static final TagKey<DamageType> SONIC = damageTag("counter_sonic");
    private static final TagKey<EntityType<?>> EXCLUDED = entityTag("counter_excluded");
    private static final List<String> SCHOOLS = List.of("fire", "ice", "lightning", "holy", "ender", "blood", "nature", "eldritch");
    private static final List<School> SCHOOL_TAGS = SCHOOLS.stream()
            .map(name -> new School(name, damageTag("spell_school/" + name), entityTag("spell_school/" + name))).toList();
    private static final List<ProjectileKind> PROJECTILE_TAGS = List.of("lunge_ichthyo", "slug_compy", "ember_raptor",
                    "skull_raptor", "homing_ptero", "spit_dilo", "gust_ptero", "sonic_parasaur", "spell_raptor", "dart_raptor")
            .stream().map(id -> new ProjectileKind(id, entityTag("attack_born/" + id))).toList();

    private record School(String id, TagKey<DamageType> damage, TagKey<EntityType<?>> projectile) {}
    private record ProjectileKind(String id, TagKey<EntityType<?>> types) {}
    private record Birth(String kind, String variant) {}
    private record DamageReader(@Nullable Method method, boolean spell) {}

    private static final ClassValue<DamageReader> OPTIONAL_DAMAGE = new ClassValue<>() {
        @Override
        protected DamageReader computeValue(Class<?> type) {
            for (Class<?> parent = type; parent != null; parent = parent.getSuperclass()) {
                try {
                    switch (parent.getName()) {
                        case "io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile":
                            return new DamageReader(parent.getMethod("getDamage"), true);
                        case "com.tacz.guns.entity.EntityKineticBullet":
                            return new DamageReader(parent.getMethod("getDamage", Vec3.class), false);
                        default:
                            break;
                    }
                } catch (NoSuchMethodException changed) {
                    LOGGER.warn("{} has no getDamage as known; Scary Monsters' counter does its flat damage", parent.getName(), changed);
                    break;
                }
            }
            return new DamageReader(null, false);
        }
    };

    private RangedCounter() {}

    private static TagKey<DamageType> damageTag(String path) {
        return TagKey.create(Registries.DAMAGE_TYPE, ScaryMonstersAddon.id(path));
    }

    private static TagKey<EntityType<?>> entityTag(String path) {
        return TagKey.create(Registries.ENTITY_TYPE, ScaryMonstersAddon.id(path));
    }

    public static boolean isRanged(DamageSource source) {
        return source.is(CONVERTIBLE) || source.getDirectEntity() instanceof Projectile;
    }

    public static void onImpact(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        ServerPlayer player = defender(hit.getEntity(), event.getProjectile());
        if (player == null || StoppedTime.holds(player)) return;
        Projectile projectile = event.getProjectile();
        if (projectile.isRemoved() || projectile.getType().is(EXCLUDED)
                || !(projectile.getOwner() instanceof LivingEntity shooter) || !canCounter(player, shooter)) return;
        ScaryMonstersStandEntity stand = ScaryMonstersService.activeStand(player);
        if (guardTakes(stand, projectile)) {
            // a shot the counter would have taken but for the guard: the guard takes it as frontal, so the user is not
            // left with neither (owner's ruling after review); without a counter to forgo, the core's rule alone
            if ((hit.getEntity() == player || hit.getEntity() == stand)
                    && ScaryMonstersService.rangedCounterReady(player, shooter)) {
                stand.faceShot(projectile);
            }
            return;
        }
        if (ScaryMonstersService.counterRangedAttack(player, shooter, () -> {
            Birth kind = projectileKind(projectile);
            float damage = projectileDamage(player, projectile, shooter, hit.getLocation());
            return AttackBorn.spawn(player, shooter, hit.getLocation(), kind.kind(), kind.variant(), damage, potion(projectile));
        })) {
            event.setCanceled(true);
            projectile.discard();
        }
    }

    /*
     * The user a shot meets. Scary Monsters stands on its user (1.16 offset 0, 0, 0), invisible and in a box a little
     * larger than a player's, so a shot at an idle user meets the Stand first and would glance off it unseen. A counter's
     * own dart raptor is born where the shot met him, stands there a moment and runs at the shooter, in the line of the
     * next shot all the way (r773f5 SRI-8-M c; L3: met 5.4 out, on its way). A shot that went on past it would meet him or
     * his Stand at his side is a shot at him, wherever along it the raptor is. A shot only at the raptor (him spared) is
     * the raptor's.
     */
    @Nullable
    private static ServerPlayer defender(Entity hit, Projectile projectile) {
        if (hit instanceof ServerPlayer player) return player;
        if (hit instanceof ScaryDinosaurEntity born && born.isAttackBorn() && born.getOwnerUuid() != null
                && hit.level().getPlayerByUUID(born.getOwnerUuid()) instanceof ServerPlayer owner) {
            return headsFor(projectile, owner) ? owner : null;
        }
        return hit instanceof ScaryMonstersStandEntity stand && stand.isFollowingUser() && !StandMeleeReach.isAwayToStrike(stand)
                && stand.getUser() instanceof ServerPlayer user && ScaryMonstersService.activeStand(user) == stand ? user : null;
    }

    // the shot's line, past whatever stopped it, to beyond the user or the first block it would meet (a shot's own block
    // rule): whether it meets him or his Stand at his side
    private static boolean headsFor(Projectile projectile, ServerPlayer user) {
        Vec3 motion = projectile.getDeltaMovement();
        if (motion.lengthSqr() < 1.0E-7D) return false;
        Vec3 from = projectile.position();
        Vec3 to = from.add(motion.normalize().scale(from.distanceTo(user.getBoundingBox().getCenter()) + 2.0D));
        BlockHitResult wall = projectile.level().clip(
                new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
        if (crosses(user.getBoundingBox(), from, to)) return true;
        ScaryMonstersStandEntity stand = ScaryMonstersService.activeStand(user);
        return stand != null && stand.isFollowingUser() && !StandMeleeReach.isAwayToStrike(stand)
                && crosses(stand.getBoundingBox(), from, to);
    }

    // as a projectile picks what it hits (ProjectileUtil, 0.3 about each box)
    private static boolean crosses(AABB box, Vec3 from, Vec3 to) {
        AABB picked = box.inflate(0.3D);
        return picked.contains(from) || picked.clip(from, to).isPresent();
    }

    /*
     * The held guard takes a shot it faces: by where the shot is (the core's guard rule) or by where it comes from. The
     * first alone misses a frontal arrow that is still close and high when the user looks down at its shooter. Both ask
     * the core's rule, so its 60 degrees and its time-stop gate hold for the second too.
     */
    private static boolean guardTakes(@Nullable StandEntity stand, Projectile projectile) {
        if (stand == null || !stand.isFollowingUser() || !stand.isStandBlocking()) return false;
        if (stand.canBlockFromAngle(projectile.position())) return true;
        Vec3 motion = projectile.getDeltaMovement();
        return motion.lengthSqr() > 1.0E-7D && stand.canBlockFromAngle(stand.position().subtract(motion));
    }

    public static boolean onDamage(ServerPlayer player, DamageSource source, float damage) {
        if (!(source.getEntity() instanceof LivingEntity shooter) || !canCounter(player, shooter)) return false;
        Projectile projectile = source.getDirectEntity() instanceof Projectile direct ? direct : null;
        if (projectile != null && (projectile.getType().is(EXCLUDED) || projectile.isRemoved()
                || projectile.getOwner() != shooter)) return false;
        // a shot the held guard faces reached the body past the Stand: the core's guard has it, not the counter
        if (projectile != null && guardTakes(ScaryMonstersService.activeStand(player), projectile)) return false;
        boolean converted = ScaryMonstersService.counterRangedAttack(player, shooter, () -> {
            Birth kind = damageKind(source, projectile);
            Vec3 impact = projectile != null ? projectile.position() : player.getBoundingBox().getCenter();
            return AttackBorn.spawn(player, shooter, impact, kind.kind(), kind.variant(), damage, potion(projectile));
        });
        if (converted && projectile != null) projectile.discard();
        return converted;
    }

    private static boolean canCounter(ServerPlayer player, LivingEntity shooter) {
        return ScaryMonstersConfig.ATTACK_BORN_ENABLED.get() && shooter != player && shooter.isAlive()
                && !shooter.isSpectator() && !player.isAlliedTo(shooter) && !CreatureBonds.alliedByBond(player, shooter)
                && (!(shooter instanceof Player other) || player.canHarmPlayer(other));
    }

    private static Birth damageKind(DamageSource source, @Nullable Projectile projectile) {
        if (source.is(SONIC)) return new Birth("sonic_parasaur", "");
        if (source.is(BULLET)) return new Birth("slug_compy", "");
        for (School school : SCHOOL_TAGS) {
            if (source.is(school.damage())) return new Birth("spell_raptor", school.id());
        }
        if ("irons_spellbooks".equals(source.typeHolder().unwrapKey().map(key -> key.location().getNamespace()).orElse(""))) {
            return new Birth("spell_raptor", "arcane");
        }
        if (projectile != null) return projectileKind(projectile);
        return source.is(DamageTypeTags.IS_PROJECTILE) ? new Birth("dart_raptor", "") : new Birth("spell_raptor", "arcane");
    }

    private static Birth projectileKind(Projectile projectile) {
        for (ProjectileKind kind : PROJECTILE_TAGS) {
            if (!projectile.getType().is(kind.types())) continue;
            return new Birth(kind.id(), "spell_raptor".equals(kind.id()) ? school(projectile) : "");
        }
        DamageReader reader = OPTIONAL_DAMAGE.get(projectile.getClass());
        if (reader.spell()) return new Birth("spell_raptor", school(projectile));
        if (reader.method() != null) return new Birth("slug_compy", "");
        return new Birth("dart_raptor", "");
    }

    private static String school(Projectile projectile) {
        for (School school : SCHOOL_TAGS) if (projectile.getType().is(school.projectile())) return school.id();
        return "arcane";
    }

    private static PotionContents potion(@Nullable Projectile projectile) {
        return projectile instanceof AbstractArrow arrow
                ? arrow.getPickupItemStackOrigin().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
                : PotionContents.EMPTY;
    }

    private static float projectileDamage(ServerPlayer target, Projectile projectile, LivingEntity shooter, Vec3 impact) {
        if (projectile instanceof ThrownTrident trident) {
            return EnchantmentHelper.modifyDamage(target.serverLevel(), trident.getWeaponItem(), target,
                    projectile.damageSources().trident(trident, shooter), 8.0F);
        }
        if (projectile instanceof AbstractArrow arrow) {
            float base = (float) arrow.getBaseDamage();
            if (arrow.getWeaponItem() != null) {
                base = EnchantmentHelper.modifyDamage(target.serverLevel(), arrow.getWeaponItem(), target,
                        projectile.damageSources().arrow(arrow, shooter), base);
            }
            int damage = Mth.ceil(Mth.clamp(arrow.getDeltaMovement().length() * base, 0.0D, Integer.MAX_VALUE));
            return arrow.isCritArrow() ? Math.min((long) damage + target.getRandom().nextInt(damage / 2 + 2), Integer.MAX_VALUE)
                    : damage;
        }
        DamageReader reader = OPTIONAL_DAMAGE.get(projectile.getClass());
        if (reader.method() != null) {
            try {
                Object measured = reader.spell() ? reader.method().invoke(projectile) : reader.method().invoke(projectile, impact);
                if (measured instanceof Number number && Float.isFinite(number.floatValue())) return number.floatValue();
            } catch (ReflectiveOperationException ignored) {
                // Some optional projectile implementations do not expose their impact damage.
            }
        }
        EntityType<?> type = projectile.getType();
        if (type == EntityType.FIREBALL) return 6.0F;
        if (type == EntityType.SMALL_FIREBALL) return 5.0F;
        if (type == EntityType.WITHER_SKULL) return 8.0F;
        if (type == EntityType.SHULKER_BULLET) return 4.0F;
        if (type == EntityType.LLAMA_SPIT || type == EntityType.WIND_CHARGE || type == EntityType.BREEZE_WIND_CHARGE) return 1.0F;
        return 2.0F;
    }
}
