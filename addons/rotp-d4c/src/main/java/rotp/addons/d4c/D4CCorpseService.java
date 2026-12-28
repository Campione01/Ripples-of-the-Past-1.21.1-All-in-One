package rotp.addons.d4c;

import rotp.core.api.interplay.Elements;
import net.minecraft.world.damagesource.DamageTypes;
import static rotp.core.api.entity.LivingRevivalKind.LETHAL_DAMAGE_RESCUE;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandStaminaModifiers;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import rotp.addons.d4c.entity.D4CMinionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

public final class D4CCorpseService {
    private static final String SPINE_READY_AT =
            "rotp_d4c.phase2b.spine_ready_at";
    private static final String EYES_NIGHT_VISION =
            "rotp_d4c.phase2b.eyes_night_vision";
    private static final String PART_EFFECTS =
            "rotp_d4c.corpse_part_effects";

    // By identity: an equal effect from somebody else is still purged.
    private static final Set<MobEffectInstance> CROSSED_EFFECTS =
            Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());

    private D4CCorpseService() {}

    public static void tickPlayer(ServerPlayer player) {
        boolean complete = has(player, D4CAddon.COMPLETE_SAINT_CORPSE.get());
        tickPartEffects(player, item -> complete || has(player, item));
        // 1.16 af.ab: Love Train grants Night Vision too; the owned-corpse
        // check keeps it through the expiry tick until the corpse returns
        boolean loveTrainSight = player.hasEffect(D4CAddon.LOVE_TRAIN)
                || D4CPhase2BService.ownsLoveTrainCorpse(player);
        if (loveTrainSight) {
            refreshNightVision(player);
        } else {
            clearNightVision(player);
        }

        if (player.hasEffect(D4CAddon.LOVE_TRAIN)) {
            // manga mode: the vessel's conditions and tether may end it here
            D4CLoveTrainManga.tickUser(player);
            if (player.hasEffect(D4CAddon.LOVE_TRAIN)) {
                tickLoveTrain(player);
            }
        } else if (D4CPhase2BService.ownsLoveTrainCorpse(player)) {
            // Love Train expired: 1.16 af.ab returned the corpse with a message
            D4CPhase2BService.endExpiredLoveTrain(player);
            D4CPhase2BService.returnLoveTrainCorpse(player);
            D4CPhase2BService.notify(player,
                    D4CPhase2BService.MSG_LOVE_TRAIN_EXPIRE_RETURN_CORPSE);
        }
        releaseUnheld(player, false);
        markCorpse(player);
    }

    static void tickCompanion(LivingEntity companion) {
        // One custody lookup covers the carried and absorbed parts, including wrapped parts.
        refreshCompanion(companion, D4CNpcCustody.passiveParts(companion), true);
    }

    static void refreshCompanion(LivingEntity companion, Set<Item> parts) {
        // During a reversible commit refresh only the modifiers. The ordinary tick owns irreversible cures.
        refreshCompanion(companion, parts, false);
    }

    private static void refreshCompanion(LivingEntity companion, Set<Item> parts, boolean cleanse) {
        if (!parts.isEmpty()) {
            tickPartEffects(companion, parts::contains, cleanse);
        }
        // Suppression or removal may happen in the same tick as the last refresh.
        releaseUnheld(companion, parts.isEmpty());
    }

    private static void tickPartEffects(LivingEntity holder, Predicate<Item> holds) {
        tickPartEffects(holder, holds, true);
    }

    private static void tickPartEffects(LivingEntity holder, Predicate<Item> holds, boolean cleanse) {
        if (holds.test(D4CAddon.SAINT_CORPSE_HEART.get())) {
            refresh(holder, MobEffects.REGENERATION, 2);
            if (cleanse) {
                holder.removeEffect(MobEffects.POISON);
                holder.removeEffect(MobEffects.WITHER);
            }
        }
        if (holds.test(D4CAddon.SAINT_CORPSE_RIGHT_ARM.get())) {
            refresh(holder, MobEffects.DAMAGE_BOOST, 1);
        }
        if (holds.test(D4CAddon.SAINT_CORPSE_EARS.get())) {
            // 1.16 ao: Water Breathing + Dolphin's Grace
            refresh(holder, MobEffects.WATER_BREATHING, 0);
            refresh(holder, MobEffects.DOLPHINS_GRACE, 0);
        }
        if (holds.test(D4CAddon.SAINT_CORPSE_LEGS.get())) {
            refresh(holder, MobEffects.MOVEMENT_SPEED, 1);
            refresh(holder, MobEffects.JUMP, 1);
        }
        if (holds.test(D4CAddon.SAINT_CORPSE_THORAX.get())) {
            refresh(holder, MobEffects.DAMAGE_RESISTANCE, 1);
        }
        if (holds.test(D4CAddon.SAINT_CORPSE_HEAD.get())) {
            if (holder instanceof Player) {
                refresh(holder, MobEffects.SATURATION, 0);
            }
            refresh(holder, MobEffects.DIG_SPEED, 1);
            refresh(holder, MobEffects.FIRE_RESISTANCE, 0);
        }
    }

    private static void tickLoveTrain(ServerPlayer player) {
        List<MobEffectInstance> effects =
                new ArrayList<>(player.getActiveEffects());
        for (MobEffectInstance effect : effects) {
            if (effect.getEffect().value().getCategory()
                    == MobEffectCategory.HARMFUL
                    && !CROSSED_EFFECTS.contains(effect)) {
                player.removeEffect(effect.getEffect());
            }
        }
        refresh(player, MobEffects.MOVEMENT_SPEED, 0);
        refresh(player, MobEffects.FIRE_RESISTANCE, 0);
        if (player.getFoodData().getFoodLevel() < 20) {
            player.getFoodData().setFoodLevel(20);
        }
        if (player.getFoodData().getSaturationLevel() < 5.0F) {
            player.getFoodData().setSaturation(5.0F);
        }
        ServerLevel level = player.serverLevel();
        if (player.hasEffect(D4CAddon.LOVE_TRAIN_LIGHT_WALL)) {
            tickLightWall(level, player);
        }

        StandPower power = StandPower.get(player);
        if (power != null
                && power.getSummonedStandEntity()
                        instanceof StandEntity stand) {
            stand.addEffect(new MobEffectInstance(
                    D4CAddon.LOVE_TRAIN,
                    D4CPhase2BSpec.EFFECT_REFRESH_TICKS,
                    0,
                    false,
                    false,
                    true));
            repelAndIntercept(
                    player.serverLevel(), stand, player, 2.0D);
        }

        repelAndIntercept(level, player, player, 3.0D);
    }

    private static void tickLightWall(
            ServerLevel level,
            ServerPlayer player) {
        long gameTime = level.getGameTime();
        if (gameTime
                % D4CPhase2BSpec
                        .LIGHT_WALL_FLUID_CLEAR_INTERVAL_TICKS
                == 0L) {
            clearLightWallFluids(player);
        }
        interceptLightWallProjectiles(level, player);
        if (gameTime
                % D4CPhase2BSpec
                        .LIGHT_WALL_ENTITY_PUSH_INTERVAL_TICKS
                == 0L) {
            pushEntitiesAcrossLightWall(level, player);
        }
        forceEntitiesOffLightWall(level, player);
    }

    /** How far the wall runs before and behind its user, in blocks. */
    public static int lightWallRange(Player user) {
        return Math.round(D4CPhase2BSpec.LIGHT_WALL_RANGE * StandUserSize.stand(user).rangeScale());
    }

    private static void interceptLightWallProjectiles(
            ServerLevel level,
            ServerPlayer player) {
        Vec3 axis = lightWallAxis(player);
        int range = lightWallRange(player);
        double negativeX = player.getX() - axis.x * range;
        double negativeZ = player.getZ() - axis.z * range;
        double positiveX = player.getX() + axis.x * range;
        double positiveZ = player.getZ() + axis.z * range;
        AABB searchBounds = new AABB(
                Math.min(negativeX, positiveX) - 2.0D,
                player.getY()
                        + D4CPhase2BSpec
                                .LIGHT_WALL_PROJECTILE_MIN_Y_OFFSET,
                Math.min(negativeZ, positiveZ) - 2.0D,
                Math.max(negativeX, positiveX) + 2.0D,
                player.getY()
                        + D4CPhase2BSpec
                                .LIGHT_WALL_PROJECTILE_MAX_Y_OFFSET,
                Math.max(negativeZ, positiveZ) + 2.0D);
        boolean intercepted = false;
        for (Projectile projectile : level.getEntitiesOfClass(
                Projectile.class, searchBounds)) {
            if (projectile.isRemoved()) {
                continue;
            }
            Entity projectileOwner = projectile.getOwner();
            if (projectileOwner != null
                    && projectileOwner.getUUID().equals(
                            player.getUUID())) {
                continue;
            }
            if (!touchesLightWall(player, axis, projectile)
                    || crossesLoveTrain(player, projectile)) {
                continue;
            }
            projectile.discard();
            intercepted = true;
        }
        if (intercepted) {
            punishLightWallInterception(level, player);
        }
    }

    private static boolean touchesLightWall(
            ServerPlayer player,
            Vec3 axis,
            Projectile projectile) {
        double projectileY = projectile.getY();
        if (projectileY
                        < player.getY()
                                + D4CPhase2BSpec
                                        .LIGHT_WALL_PROJECTILE_MIN_Y_OFFSET
                || projectileY
                        > player.getY()
                                + D4CPhase2BSpec
                                        .LIGHT_WALL_PROJECTILE_MAX_Y_OFFSET) {
            return false;
        }
        int range = lightWallRange(player);
        for (int distance = -range; distance <= range; distance++) {
            if (distance == 0) {
                continue;
            }
            double wallX = player.getX() + axis.x * distance;
            double wallZ = player.getZ() + axis.z * distance;
            if (Math.abs(projectile.getX() - wallX) <= 1.0D
                    && Math.abs(projectile.getZ() - wallZ) <= 1.0D) {
                return true;
            }
        }
        return false;
    }

    private static void punishLightWallInterception(
            ServerLevel level,
            ServerPlayer player) {
        float size = StandUserSize.moveSizeScale(player);
        double horizontal = D4CPhase2BSpec.LIGHT_WALL_PUNISH_HORIZONTAL_RANGE * size;
        double vertical = D4CPhase2BSpec.LIGHT_WALL_PUNISH_VERTICAL_RANGE * size;
        AABB punishmentBounds = new AABB(player.position(), player.position())
                .inflate(horizontal, vertical, horizontal);
        for (LivingEntity living : level.getEntitiesOfClass(
                LivingEntity.class,
                punishmentBounds,
                candidate -> candidate != player
                        && !(candidate instanceof Player)
                        && !isUntouchable(candidate, player, Kind.VITALS))) {
            // dealt from the user's tick, outside the Stand's code: the user's Stand's damage share applies
            try (var running = StandDamageContext.enter(d4cStand(player))) {
                Elements.hurtAs(living, DamageTypes.MAGIC,
                        D4CPhase2BSpec.LIGHT_WALL_PUNISH_DAMAGE, player, player);
            }
            Vec3 direction = living.position()
                    .subtract(player.position())
                    .normalize()
                    .scale(0.5D);
            living.push(direction.x, 0.2D, direction.z);
            living.hurtMarked = true;
        }
    }

    private static void pushEntitiesAcrossLightWall(
            ServerLevel level,
            ServerPlayer player) {
        Vec3 axis = lightWallAxis(player);
        int range = lightWallRange(player);
        for (int distance = -range; distance <= range; distance++) {
            if (distance == 0) {
                continue;
            }
            double wallX = player.getX() + axis.x * distance;
            double wallZ = player.getZ() + axis.z * distance;
            AABB bounds = new AABB(
                    wallX - 0.5D,
                    player.getY() - 0.5D,
                    wallZ - 0.5D,
                    wallX + 0.5D,
                    player.getY() + 3.5D,
                    wallZ + 0.5D);
            for (LivingEntity living : level.getEntitiesOfClass(
                    LivingEntity.class,
                    bounds,
                    candidate -> !isLightWallPushImmune(
                            candidate, player))) {
                double normalX = axis.z;
                double normalZ = -axis.x;
                double deltaX = living.getX() - wallX;
                double deltaZ = living.getZ() - wallZ;
                if (deltaX * normalX + deltaZ * normalZ < 0.0D) {
                    normalX = -normalX;
                    normalZ = -normalZ;
                }
                living.push(
                        normalX * 0.5D,
                        0.1D,
                        normalZ * 0.5D);
                living.hurtMarked = true;
            }
        }
    }

    private static void forceEntitiesOffLightWall(
            ServerLevel level,
            ServerPlayer player) {
        Vec3 axis = lightWallAxis(player);
        int range = lightWallRange(player);
        for (int distance = -range; distance <= range; distance++) {
            if (distance == 0) {
                continue;
            }
            double wallX = player.getX() + axis.x * distance;
            double wallZ = player.getZ() + axis.z * distance;
            AABB bounds = new AABB(
                    wallX - 1.5D,
                    player.getY()
                            + D4CPhase2BSpec.LIGHT_WALL_MIN_Y_OFFSET,
                    wallZ - 1.5D,
                    wallX + 1.5D,
                    player.getY()
                            + D4CPhase2BSpec.LIGHT_WALL_MAX_Y_OFFSET,
                    wallZ + 1.5D);
            for (LivingEntity living : level.getEntitiesOfClass(
                    LivingEntity.class,
                    bounds,
                    candidate -> !isLightWallPushImmune(
                            candidate, player))) {
                double normalX = axis.z;
                double normalZ = -axis.x;
                double signedDistance =
                        (living.getX() - wallX) * normalX
                                + (living.getZ() - wallZ)
                                        * normalZ;
                double distanceFromWall = Math.abs(signedDistance);
                if (distanceFromWall >= 1.5D) {
                    continue;
                }
                if (signedDistance < 0.0D) {
                    normalX = -normalX;
                    normalZ = -normalZ;
                }
                double displacement = 2.0D - distanceFromWall;
                living.setPos(
                        living.getX() + normalX * displacement,
                        living.getY(),
                        living.getZ() + normalZ * displacement);
                living.push(normalX * 2.0D, 0.2D, normalZ * 2.0D);
                StandStatusOrigins.apply(living, new MobEffectInstance(
                        MobEffects.MOVEMENT_SLOWDOWN, 10, 2), player);
                living.hurtMarked = true;
            }
        }
    }

    private static boolean isLightWallPushImmune(
            LivingEntity candidate,
            ServerPlayer player) {
        return candidate == player
                || candidate.getType() == D4CAddon.D4C_ENTITY.get()
                || candidate instanceof AbstractHorse
                || candidate instanceof D4CMinionEntity
                || isUntouchable(candidate, player, Kind.DISPLACEMENT);
    }

    /** Whom neither the light nor the misfortune may touch. Only asks: the light meets the same being every tick. */
    private static boolean isUntouchable(LivingEntity being, @Nullable LivingEntity user, Kind kind) {
        return PowerEffectImmunity.test(new PowerEffectImmunity.Query(being, user, PowerClass.STAND,
                D4CAddon.id("love_train"), kind, PowerEffectImmunity.Intent.HARMFUL, false, null))
                != PowerEffectImmunity.Verdict.PASS;
    }

    /** Whether what this source does to a Love Train user reaches him instead of becoming somebody else's misfortune. */
    static boolean crossesLoveTrain(LivingEntity user, @Nullable Entity source) {
        Entity owner = source instanceof Projectile projectile ? projectile.getOwner() : source;
        return source != null && HitAnswerExemptions.isExempt(
                user, owner instanceof LivingEntity living ? living : null, source);
    }

    /** A harmful effect that crossed runs its full time: the purge leaves it. */
    static void keepCrossedEffect(MobEffectEvent.Added event) {
        if (event.getEntity().hasEffect(D4CAddon.LOVE_TRAIN)
                && event.getEffectInstance().getEffect().value().getCategory() == MobEffectCategory.HARMFUL
                && crossesLoveTrain(event.getEntity(), event.getEffectSource())) {
            // An effect that is on already takes the new one in and stays the active instance.
            CROSSED_EFFECTS.add(event.getOldEffectInstance() != null
                    ? event.getOldEffectInstance() : event.getEffectInstance());
        }
    }

    private static Vec3 lightWallAxis(ServerPlayer player) {
        double radians = Math.toRadians(player.getYRot());
        return new Vec3(
                -Math.sin(radians),
                0.0D,
                Math.cos(radians));
    }

    private static void repelAndIntercept(
            ServerLevel level,
            LivingEntity protectedEntity,
            LivingEntity owner,
            double repelRadius) {
        boolean intercepted = false;
        float size = StandUserSize.moveSizeScale(owner);
        repelRadius *= size;
        AABB projectileBounds =
                protectedEntity.getBoundingBox().inflate(3.0D * size);
        for (Projectile projectile : level.getEntitiesOfClass(
                Projectile.class, projectileBounds)) {
            if (projectile.isRemoved()) {
                continue;
            }
            Entity projectileOwner = projectile.getOwner();
            if (projectileOwner != null
                    && D4CRuntimeRules
                            .preserveLoveTrainProjectile(
                                    projectileOwner.getUUID().equals(
                                            protectedEntity.getUUID()),
                                    projectileOwner.getUUID().equals(
                                            owner.getUUID()))) {
                continue;
            }
            if (crossesLoveTrain(protectedEntity, projectile)) {
                continue;
            }
            projectile.discard();
            intercepted = true;
        }
        if (intercepted) {
            redirectMisfortune(level, protectedEntity, owner);
        }

        AABB livingBounds =
                protectedEntity.getBoundingBox().inflate(repelRadius);
        for (LivingEntity living : level.getEntitiesOfClass(
                LivingEntity.class,
                livingBounds,
                candidate -> candidate.isAlive()
                        && candidate != protectedEntity
                        && candidate != owner
                        && !(candidate instanceof AbstractHorse)
                        && !(candidate instanceof StandEntity)
                        && !isUntouchable(candidate, owner, Kind.DISPLACEMENT))) {
            double x = living.getX() - protectedEntity.getX();
            double z = living.getZ() - protectedEntity.getZ();
            double horizontalDistance = Math.sqrt(x * x + z * z);
            if (horizontalDistance <= 0.0D
                    || horizontalDistance >= repelRadius) {
                continue;
            }
            double normalizedX = x / horizontalDistance;
            double normalizedZ = z / horizontalDistance;
            double displacement =
                    repelRadius + 0.1D - horizontalDistance;
            living.setPos(
                    living.getX() + normalizedX * displacement,
                    living.getY(),
                    living.getZ() + normalizedZ * displacement);
            living.setDeltaMovement(
                    normalizedX * 0.5D,
                    living.getDeltaMovement().y,
                    normalizedZ * 0.5D);
            living.hurtMarked = true;
        }
    }

    static void clearLightWallFluids(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        double radians = Math.toRadians(player.getYRot());
        double axisX = -Math.sin(radians);
        double axisZ = Math.cos(radians);
        int range = lightWallRange(player);
        for (int distance = -range; distance <= range; distance++) {
            if (distance == 0) {
                continue;
            }
            double x = player.getX() + axisX * distance;
            double z = player.getZ() + axisZ * distance;
            for (int yOffset = D4CPhase2BSpec.LIGHT_WALL_MIN_Y_OFFSET;
                    yOffset
                            <= D4CPhase2BSpec.LIGHT_WALL_MAX_Y_OFFSET;
                    yOffset++) {
                BlockPos position = BlockPos.containing(
                        x,
                        player.getY() + yOffset,
                        z);
                Fluid fluid = level.getFluidState(position).getType();
                if (fluid == Fluids.WATER
                        || fluid == Fluids.FLOWING_WATER
                        || fluid == Fluids.LAVA
                        || fluid == Fluids.FLOWING_LAVA) {
                    var state = level.getBlockState(position);
                    var waterlogged = net.minecraft.world.level.block.state.properties
                            .BlockStateProperties.WATERLOGGED;
                    // A waterlogged block (a chest, a slab) only loses its water, never itself.
                    level.setBlockAndUpdate(
                            position,
                            state.hasProperty(waterlogged)
                                    ? state.setValue(waterlogged, false)
                                    : Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    public static void modifyIncomingDamage(
            LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level)
                || event.getAmount() <= 0.0F) {
            return;
        }

        LivingEntity attacker = resolveAttacker(event.getSource());
        if (attacker != null
                && (has(attacker, D4CAddon.SAINT_CORPSE_LEFT_ARM.get())
                        || has(
                                attacker,
                                D4CAddon.COMPLETE_SAINT_CORPSE.get()))
                && attacker.getRandom().nextFloat() < 0.1F) {
            // a killing blow is Float.MAX_VALUE: half as much again is Infinity, and the armour step turns
            // that into NaN health
            float boosted = event.getAmount() * 1.5F;
            if (Float.isFinite(boosted)) {
                event.setAmount(boosted);
            }
        }

        if (target.hasEffect(D4CAddon.LOVE_TRAIN)) {
            if (HitAnswerExemptions.isExempt(target, event.getSource())) {
                return;
            }
            event.setCanceled(true);
            if (attacker != null
                    && !event.getSource().is(
                            DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                redirectMisfortune(level, target, target);
            }
            return;
        }
    }

    // The spine answers only the health damage left after armour, Resistance and absorption, so a hit those make
    // survivable never spends its cooldown.
    public static void rescueLethalDamage(
            net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        if (target.level() instanceof ServerLevel level
                && event.getNewDamage() > 0.0F
                && event.getNewDamage() >= target.getHealth()
                && (target instanceof ServerPlayer || D4CCompanions.isCompanion(target))
                && !LivingRevivalBlockers.isBlocked(target, LETHAL_DAMAGE_RESCUE)
                && canSpineRescue(target)) {
            rescueWithSpine(level, target);
            event.setNewDamage(0.0F);
        }
    }

    // The Love Train user's Stand stands behind the misfortune it passes on, so the bystander takes its damage share.
    @Nullable
    private static StandPower d4cStand(LivingEntity user) {
        StandPower power = user != null ? StandPower.get(user) : null;
        return power != null && power.getPowerType() == D4CAddon.D4C.get() ? power : null;
    }

    /** The being that took the misfortune, or null when nobody near could take it. */
    @Nullable
    static LivingEntity redirectMisfortune(
            ServerLevel level,
            LivingEntity target,
            @Nullable LivingEntity user) {
        LivingEntity friendOf = D4CMisfortuneFilter.userOf(user);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                target.getBoundingBox().inflate(20.0D * StandUserSize.stand(user).rangeScale()),
                living -> living.isAlive()
                        && living != target
                        && !(living instanceof AbstractHorse)
                        && !(living instanceof StandEntity)
                        && !living.hasEffect(D4CAddon.LOVE_TRAIN)
                        && !D4CMisfortuneFilter.spares(friendOf, living)
                        && !isUntouchable(living, friendOf, Kind.VITALS));
        if (candidates.isEmpty()) {
            return null;
        }
        LivingEntity redirected = candidates.get(
                target.getRandom().nextInt(candidates.size()));
        try (var running = StandDamageContext.enter(d4cStand(user))) {
            Elements.hurtAs(redirected, DamageTypes.MAGIC,
                    redirected.getMaxHealth() * 0.2F, friendOf, user);
        }
        return redirected;
    }

    public static boolean hasLegs(LivingEntity entity) {
        return has(entity, D4CAddon.SAINT_CORPSE_LEGS.get())
                || has(entity, D4CAddon.COMPLETE_SAINT_CORPSE.get());
    }

    public static boolean hasHeartOrComplete(LivingEntity entity) {
        return has(entity, D4CAddon.SAINT_CORPSE_HEART.get())
                || has(entity, D4CAddon.COMPLETE_SAINT_CORPSE.get());
    }

    public static float staminaCapacityMultiplier(
            LivingEntity entity) {
        if (entity == null) {
            return 1.0F;
        }
        if (entity instanceof Player && has(entity, D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
            return 4.0F;
        }
        return 1.0F + componentCount(entity) * 0.3F;
    }

    public static float staminaRegenerationMultiplier(
            LivingEntity entity) {
        if (entity == null) {
            return 1.0F;
        }
        if (entity instanceof Player && has(entity, D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
            return 2.5F;
        }
        return 1.0F + componentCount(entity) * 0.15F;
    }

    // Apply the 1.16 factors to the Stand user, including companions with a Stand of their own.
    static void registerStaminaModifiers() {
        if (!RotpAddonApi.supportsFeature(
                RotpAddonApi.FEATURE_STAND_STAMINA_MODIFIERS_V1)) {
            return;
        }
        StandStaminaModifiers.registerMaxStamina(
                D4CAddon.id("saint_corpse_stamina"),
                power -> staminaCapacityMultiplier(power.getUser()));
        StandStaminaModifiers.registerTickGain(
                D4CAddon.id("saint_corpse_stamina"),
                power -> staminaRegenerationMultiplier(power.getUser()));
    }

    private static int componentCount(LivingEntity entity) {
        if (!(entity instanceof Player)) {
            // A complete NPC-held corpse already expands to all ten parts in this single lookup.
            return D4CNpcCustody.passiveParts(entity).size();
        }
        int count = 0;
        for (Item item : D4CSaintCorpse.parts()) {
            if (D4CSaintCorpse.hasPart(entity, D4CSaintCorpse.id(item))) {
                count++;
            }
        }
        return count;
    }

    private static boolean canSpineRescue(LivingEntity holder) {
        if (!has(holder, D4CAddon.SAINT_CORPSE_SPINE.get())
                && !has(holder, D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
            return false;
        }
        return holder.level().getGameTime()
                >= holder.getPersistentData().getLong(SPINE_READY_AT);
    }

    private static void rescueWithSpine(ServerLevel level, LivingEntity holder) {
        holder.getPersistentData().putLong(
                SPINE_READY_AT,
                level.getGameTime()
                        + D4CPhase2BSpec.SPINE_COOLDOWN_TICKS);
        // One by one from a copy: a listener of an effect's removal may change the others (King Crimson's erase ends so),
        // which removeAllEffects' own iterator does not survive.
        for (MobEffectInstance effect : List.copyOf(holder.getActiveEffects())) {
            holder.removeEffect(effect.getEffect());
        }
        holder.setHealth(1.0F);
        holder.addEffect(new MobEffectInstance(
                MobEffects.REGENERATION, 900, 1));
        holder.addEffect(new MobEffectInstance(
                MobEffects.ABSORPTION, 100, 1));
        holder.addEffect(new MobEffectInstance(
                MobEffects.FIRE_RESISTANCE, 800, 0));
        // 1.16 ao: pickup sound at pitch 0.5 plus 30 totem particles
        level.playSound(null,
                holder.getX(), holder.getY(), holder.getZ(),
                SoundEvents.ITEM_PICKUP, holder.getSoundSource(),
                1.0F, 0.5F);
        level.sendParticles(
                ParticleTypes.TOTEM_OF_UNDYING,
                holder.getX(), holder.getY() + 1.0D, holder.getZ(),
                30, 0.5D, 0.5D, 0.5D, 0.1D);
    }

    // long ambient Night Vision so vanilla's last-200-tick dimming never shows
    private static void refreshNightVision(ServerPlayer player) {
        MobEffectInstance current =
                player.getEffect(MobEffects.NIGHT_VISION);
        if (current == null
                || (!current.isInfiniteDuration()
                        && current.getDuration()
                                <= D4CPhase2BSpec
                                        .NIGHT_VISION_REFRESH_BELOW_TICKS)) {
            player.addEffect(new MobEffectInstance(
                    MobEffects.NIGHT_VISION,
                    D4CPhase2BSpec.NIGHT_VISION_REFRESH_TICKS,
                    0,
                    true,
                    false,
                    false));
        }
        player.getPersistentData().putBoolean(EYES_NIGHT_VISION, true);
    }

    // Love Train ended or a save still has the old eye effect. Only clear the corpse's ambient instance.
    private static void clearNightVision(ServerPlayer player) {
        if (!player.getPersistentData().getBoolean(EYES_NIGHT_VISION)) {
            return;
        }
        player.getPersistentData().remove(EYES_NIGHT_VISION);
        MobEffectInstance current =
                player.getEffect(MobEffects.NIGHT_VISION);
        if (current != null
                && current.isAmbient()
                && !current.isVisible()
                && !current.showIcon()
                && !current.isInfiniteDuration()
                && current.getDuration()
                        <= D4CPhase2BSpec.NIGHT_VISION_REFRESH_TICKS) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    // A long ambient instance renewed only near its end: a 40-tick instance renewed every tick sent one packet per effect
    // per tick and kept Regeneration's 12-tick heal from ever landing. An equal or stronger instance is left alone; a
    // weaker one waits underneath ours as vanilla's hidden effect. Ours has no HUD icon: the corpse shows one of its own
    // (markCorpse), and its tooltip in the inventory names these.
    static void refresh(
            LivingEntity entity,
            net.minecraft.core.Holder<
                    net.minecraft.world.effect.MobEffect> effect,
            int amplifier) {
        MobEffectInstance current = entity.getEffect(effect);
        boolean add = current == null
                || (!current.isInfiniteDuration()
                        && (current.getAmplifier() < amplifier
                                || (current.getAmplifier() == amplifier
                                        && current.getDuration()
                                                <= D4CPhase2BSpec.PART_EFFECT_REFRESH_BELOW_TICKS)));
        if (add) {
            entity.addEffect(new MobEffectInstance(
                    effect,
                    D4CPhase2BSpec.PART_EFFECT_TICKS,
                    amplifier,
                    true,
                    false,
                    false));
        }
        CompoundTag held = entity.getPersistentData().getCompound(PART_EFFECTS);
        CompoundTag entry = new CompoundTag();
        entry.putInt("Amplifier", amplifier);
        entry.putLong("HeldAt", entity.level().getGameTime());
        held.put(effectKey(effect), entry);
        entity.getPersistentData().put(PART_EFFECTS, held);
    }

    // Each effect a part held that no part held this tick: only our own instance goes, and what waited under it returns.
    static void releaseUnheld(LivingEntity holder, boolean releaseAll) {
        CompoundTag data = holder.getPersistentData();
        if (!data.contains(PART_EFFECTS)) {
            return;
        }
        CompoundTag held = data.getCompound(PART_EFFECTS);
        long now = holder.level().getGameTime();
        for (String key : List.copyOf(held.getAllKeys())) {
            CompoundTag entry = held.getCompound(key);
            if (!releaseAll && entry.getLong("HeldAt") == now) {
                continue;
            }
            held.remove(key);
            var effect = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT
                    .getHolder(net.minecraft.resources.ResourceLocation.parse(key));
            if (effect.isEmpty()) {
                continue;
            }
            MobEffectInstance current = holder.getEffect(effect.get());
            // A beacon's effect is ambient too, but it shows its icon; only the part's own hidden instance goes.
            if (current == null
                    || !partEffect(current)
                    || current.isInfiniteDuration()
                    || current.getAmplifier() != entry.getInt("Amplifier")
                    || current.getDuration() > D4CPhase2BSpec.PART_EFFECT_TICKS) {
                continue;
            }
            MobEffectInstance waiting = current.hiddenEffect;
            holder.removeEffect(effect.get());
            if (waiting != null && waiting.getDuration() > 0) {
                holder.addEffect(new MobEffectInstance(
                        waiting.getEffect(), waiting.getDuration(), waiting.getAmplifier(), waiting.isAmbient(),
                        waiting.isVisible(), waiting.showIcon(), waiting.hiddenEffect));
            }
        }
        if (held.isEmpty()) {
            data.remove(PART_EFFECTS);
        }
        else {
            data.put(PART_EFFECTS, held);
        }
    }

    /** A part's effect as refresh grants it: ambient, no particles, no HUD icon (the corpse's own icon stands for it). */
    public static boolean partEffect(MobEffectInstance effect) {
        return effect.isAmbient() && !effect.isVisible() && !effect.showIcon();
    }

    // One HUD icon for everything the corpse's parts grant (owner's call, 2026-12-03, G6-D10): it stays while any part
    // effect does, and goes with the last one. It changes nothing but what the HUD shows.
    private static void markCorpse(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        boolean held = data.contains(PART_EFFECTS) || data.getBoolean(EYES_NIGHT_VISION);
        MobEffectInstance mark = player.getEffect(D4CAddon.SAINTS_CORPSE);
        if (held) {
            if (mark == null || (!mark.isInfiniteDuration()
                    && mark.getDuration() <= D4CPhase2BSpec.PART_EFFECT_REFRESH_BELOW_TICKS)) {
                // By its namespace the core would take this sign for a foreign Stand's power and refuse it on the immune.
                PowerEffectImmunity.runAfterPass(player, Kind.STATE, () -> player.addEffect(new MobEffectInstance(
                        D4CAddon.SAINTS_CORPSE,
                        D4CPhase2BSpec.PART_EFFECT_TICKS,
                        0,
                        true,
                        false,
                        true)));
            }
        }
        else if (mark != null) {
            player.removeEffect(D4CAddon.SAINTS_CORPSE);
        }
    }

    private static String effectKey(
            net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect) {
        return effect.unwrapKey().map(key -> key.location().toString()).orElse("unknown");
    }

    private static boolean has(LivingEntity entity, Item item) {
        if (!(entity instanceof Player)) return D4CNpcCustody.hasPassive(entity, item);
        return D4CPhase2BService.hasCorpseItem(entity, item);
    }

    @Nullable
    private static LivingEntity resolveAttacker(DamageSource source) {
        LivingEntity living = resolveLiving(source.getEntity());
        return living != null ? living
                : resolveLiving(source.getDirectEntity());
    }

    @Nullable
    private static LivingEntity resolveLiving(Entity entity) {
        if (entity instanceof StandEntity stand
                && stand.getUser() != null) {
            return stand.getUser();
        }
        return entity instanceof LivingEntity living ? living : null;
    }
}
