package rotp.addons.whitealbum;

import rotp.core.JojoModConfig;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.whitealbum.ability.WhiteAlbumFreezeAbility;
import rotp.addons.whitealbum.entity.WhiteAlbumControllerEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = WhiteAlbumAddon.MOD_ID)
public final class WhiteAlbumGameEvents {
    private static final ResourceLocation ARMOR_MODIFIER =
            WhiteAlbumAddon.id("white_album_armor");
    private static final ResourceLocation SUIT = WhiteAlbumAddon.id("suit");

    private WhiteAlbumGameEvents() {}

    public static void registerAttributes(
            EntityAttributeCreationEvent event) {
        event.put(
                WhiteAlbumAddon.WHITE_ALBUM_CONTROLLER.get(),
                StandEntity.createAttributes().build());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(
            LivingIncomingDamageEvent event) {
        LivingEntity user = event.getEntity();
        // 1.16 blockDamage ran on every accepted hit, a 0-damage one too, so
        // it still froze the attacker; only a player's 0 hit never got here.
        if (user.level().isClientSide()) {
            return;
        }

        WhiteAlbumControllerEntity controller =
                WhiteAlbumAddon.controller(user);
        if (controller == null) {
            return;
        }

        // Donor blockDamage tested the direct entity, so an arrow's shooter
        // is not an attacker; a Stand resolves to its user for the living
        // reduction and break test only.
        Entity direct = event.getSource().getDirectEntity();
        LivingEntity resolved = resolveLiving(direct);
        LivingEntity attacker = resolved != user ? resolved : null;
        // The donor froze the direct entity, the Stand itself for a Stand's
        // hit; Freeze refuses cold-immune Stands, as it did in 1.16. A suit
        // whose wearer a stop of time holds freezes nobody.
        LivingEntity frozen = StoppedTime.holds(user) ? null
                : direct instanceof StandEntity stand
                        ? stand
                        : attacker;
        // The same test LivingEntity.hurt makes before it subtracts lastHurt.
        boolean hurtCooldown = user.invulnerableTime > 10
                && !event.getSource().is(
                        DamageTypeTags.BYPASSES_COOLDOWN);

        // 1.16 canceled only the entity-less sun ultraviolet while the Stand
        // was out; its cold cancel sat under a direct-entity test that the
        // entity-less COLD never passed, so cold hits land. Vanilla freezing
        // (powder snow, newer than 1.16) stays canceled as a port choice.
        if (direct == null
                && (event.getSource().is(
                                ModDamageTypes.ULTRAVIOLET)
                        || event.getSource().is(
                                        DamageTypeTags.IS_FREEZING)
                                && !event.getSource().is(
                                        ModDamageTypes.VAMPIRE_FREEZE))) {
            event.setCanceled(true);
            return;
        }

        StandPower power = StandPower.get(user);
        if (!controller.isStandBlocking()
                || direct == null
                || power == null) {
            event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> {
                hitReactions(controller, frozen, direct, container.getNewDamage() > 0.0F);
                return reduction;
            });
            return;
        }

        float incoming = event.getAmount();
        boolean livingAttacker = attacker != null;
        boolean standAttack = event.getSource().is(
                ModDamageTypes.STAND_ATTACK);
        float multiplier = standAttack
                ? JojoModConfig
                        .getCommonConfigInstance(false)
                        .standDamageMultiplier
                        .get()
                        .floatValue()
                : 1.0F;
        boolean projectile = event.getSource().is(
                DamageTypeTags.IS_PROJECTILE);
        boolean irreflectable = direct.getType().is(
                WhiteAlbumTags.IRREFLECTABLE);
        // Donor blockDamage charged and judged its LivingHurtEvent amount:
        // the full hit, or amount - lastHurt inside the cooldown.
        float[] hurtAmount = {incoming};
        float removed;
        if (hurtCooldown) {
            // 1.16 compared the raw hit with a raw lastHurt and reduced only
            // the excess, so leave it raw and cut the excess where vanilla
            // subtracts lastHurt, still before armor.
            removed = 0.0F;
            event.addReductionModifier(DamageContainer.Reduction.INVULNERABILITY, (container, lastHurt) -> {
                float amount = container.getNewDamage();
                hurtAmount[0] = Math.max(amount - lastHurt, 0.0F);
                return amount - guardReduce(
                        hurtAmount[0], livingAttacker, standAttack, multiplier, projectile, irreflectable);
            });
        }
        else {
            float amount = guardReduce(
                    incoming, livingAttacker, standAttack, multiplier, projectile, irreflectable);
            removed = incoming - amount;
            event.setAmount(amount);
        }
        // Armor reduction callbacks run only after shield and hurt-cooldown rejection.
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> {
            hitReactions(controller, frozen, direct, container.getNewDamage() > 0.0F);
            if (!hurtCooldown && container.getBlockedDamage() <= 0.0F) {
                // Vanilla stored the reduced fresh hit as lastHurt; 1.16
                // stored the raw one, which the next hit is compared with.
                user.lastHurt += removed;
            }
            float hurt = hurtAmount[0];
            boolean paid = power.consumeStamina(
                    hurt * WhiteAlbumSpec.GUARD_STAMINA_PER_DAMAGE);
            if (frozen != null) {
                WhiteAlbumEffects.freeze(user, frozen, 30, 0);
            }
            // No sound per hit: 1.16 played ice_shield only as the guard's start shout.
            if (guardBreaks(hurt, livingAttacker, standAttack, multiplier) || !paid
                    || !power.isStaminaInfinite() && power.getStamina() <= 0.0F) {
                breakGuard(controller);
            }
            return reduction;
        });
    }

    // Donor blockDamage froze the direct entity for 20 ticks on every hit
    // the hurt cooldown let through. The 1.16 core stopped a held Freeze
    // (cancelHeldOnGettingAttacked) only after such a hit still dealt
    // damage, and only when it had a direct entity.
    private static void hitReactions(
            WhiteAlbumControllerEntity controller,
            LivingEntity frozen,
            Entity direct,
            boolean dealsDamage) {
        if (frozen != null) {
            WhiteAlbumEffects.freeze(controller.getUser(), frozen, 20, 0);
        }
        EntityActionInstance action =
                controller.getCurStandAction();
        if (direct != null
                && dealsDamage
                && action != null
                && action.ability
                        instanceof WhiteAlbumFreezeAbility
                && action.getPhase() == ActionPhase.PERFORM) {
            action.startRecovery();
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(
            PlayerTickEvent.Post event) {
        Player user = event.getEntity();
        if (user.level().isClientSide()) {
            return;
        }

        WhiteAlbumControllerEntity controller =
                WhiteAlbumAddon.controller(user);
        // 1.16 GameplayHandler.highPlayerTick: suited with an empty main
        // hand, the user's own attacks hurt Stands; unsuited, it is removed.
        AttributeInstance armor =
                user.getAttribute(Attributes.ARMOR);
        if (controller == null) {
            clearInactiveSuit(user, armor);
            tickRecalledToggles(user);
            return;
        }
        if (user.getMainHandItem().isEmpty()) {
            NativeGifts.lend(user, SUIT, NativeGift.INTEGRATED_STAND, 1, 20);
        }

        StandPower power = StandPower.get(user);
        if (power == null) {
            return;
        }

        user.removeEffect(ModStatusEffects.FREEZE);
        user.setTicksFrozen(0);
        refreshArmor(user, armor);
        applyIceSpeed(user);
        applyAura(user, controller, false);
        if (user.tickCount % WhiteAlbumSpec.AURA_EFFECT_TICKS == 0) {
            WhiteAlbumIce.douseNearby(user);
        }

        if (controller.pollGuardStarted()) {
            // 1.16 WA_BLOCK .shout(): the only ice_shield cue, a user voice
            // line that stays silent while sneaking.
            Ability guard = power.getAbility(WhiteAlbumAddon.GUARD_NAME);
            if (guard != null) {
                guard.sayShout(user, WhiteAlbumAddon.ICE_SHIELD);
            }
        }

        if (controller.isStandBlocking()) {
            EntityActionInstance action =
                    controller.getCurStandAction();
            if (action != null) {
                action.userWalkSpeed =
                        WhiteAlbumSpec
                                .GUARD_USER_WALK_SPEED;
            }
            // No upkeep: 1.16's guard was a plain held StandAction, whose
            // staminaCostTick(6) only set the cost drawn on its icon; the
            // core charged per-tick stamina for Stand entity actions alone.
            applyAura(user, controller, true);
        }

        if (controller.isGentlyWeepsActive()
                && !power.consumeStamina(
                        WhiteAlbumSpec
                                .GENTLY_WEEPS_STAMINA_PER_TICK,
                        true)) {
            controller.setGentlyWeepsActive(false);
        }

        if (controller.isFreezeFloorActive()) {
            if (power.consumeStamina(
                    WhiteAlbumSpec
                            .FREEZE_FLOOR_STAMINA_PER_TICK,
                    true)) {
                WhiteAlbumIce.freezeFloor(
                        user, user.level());
            }
            else {
                controller.setFreezeFloorActive(false);
            }
        }

        if (!power.isStaminaInfinite()) {
            // Donor highPlayerTick cleared both toggles at 2 stamina or less;
            // its guard branch cleared them below 2.5 and dropped the guard
            // only once stamina reached 0.
            float stamina = power.getStamina();
            boolean guarding = controller.isStandBlocking();
            if (stamina <= 2.0F || guarding && stamina < 2.5F) {
                stopToggles(controller);
            }
            if (guarding && stamina <= 0.0F) {
                breakGuard(controller);
            }
        }
    }

    @SubscribeEvent
    public static void onStandNullification(StandNullificationEvent.Others event) {
        for (LivingEntity living : event.getLevel().getEntities(EntityTypeTest.forClass(LivingEntity.class),
                entity -> entity.isAlive() && event.isInRange(entity))) {
            if (!event.isCastersOwn(living)) {
                stopWhiteAlbum(living);
            }
            WhiteAlbumEffects.endFreeze(living, event);
        }
    }

    private static void stopWhiteAlbum(LivingEntity user) {
        WhiteAlbumControllerEntity controller = WhiteAlbumAddon.controller(user);
        WhiteAlbumControllerEntity toggles = controller != null ? controller : WhiteAlbumControllerEntity.recalled(user);
        if (toggles == null) {
            return;
        }
        // An ordinary recall keeps these switches. End them first, then use the native recall teardown.
        stopToggles(toggles);
        WhiteAlbumControllerEntity.forgetRecalled(user);
        if (controller != null) {
            WhiteAlbumAddon.WHITE_ALBUM.get().forceUnsummon(user, StandPower.get(user));
        }
        if (user instanceof Player player) {
            clearInactiveSuit(player, player.getAttribute(Attributes.ARMOR));
            WhiteAlbumEffects.endIceSpeed(player);
        }
    }

    private static void clearInactiveSuit(Player user, AttributeInstance armor) {
        NativeGifts.takeBack(user, SUIT);
        NativeGifts.takeBack(user, WhiteAlbumControllerEntity.PUNCH);
        if (armor != null) {
            armor.removeModifier(ARMOR_MODIFIER);
        }
    }

    private static void stopToggles(WhiteAlbumControllerEntity controller) {
        controller.setGentlyWeepsActive(false);
        controller.setFreezeFloorActive(false);
    }

    // The suit, its armor and its guard went with the recall; what the two toggles do goes on, at the same stamina.
    private static void tickRecalledToggles(Player user) {
        WhiteAlbumControllerEntity recalled =
                WhiteAlbumControllerEntity.recalled(user);
        StandPower power = StandPower.get(user);
        if (recalled == null || power == null) {
            return;
        }
        if (recalled.isGentlyWeepsActive()
                && !power.consumeStamina(
                        WhiteAlbumSpec
                                .GENTLY_WEEPS_STAMINA_PER_TICK,
                        true)) {
            recalled.setGentlyWeepsActive(false);
        }
        if (recalled.isFreezeFloorActive()) {
            if (power.consumeStamina(
                    WhiteAlbumSpec
                            .FREEZE_FLOOR_STAMINA_PER_TICK,
                    true)) {
                WhiteAlbumIce.freezeFloor(user, user.level());
            }
            else {
                recalled.setFreezeFloorActive(false);
            }
        }
        if (!power.isStaminaInfinite() && power.getStamina() <= 2.0F) {
            stopToggles(recalled);
        }
        if (!recalled.isGentlyWeepsActive()
                && !recalled.isFreezeFloorActive()) {
            WhiteAlbumControllerEntity.forgetRecalled(user);
        }
    }

    @SubscribeEvent
    public static void onLogout(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        WhiteAlbumControllerEntity.forgetRecalled(event.getEntity());
    }

    @SubscribeEvent
    public static void onProjectileImpact(
            ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (projectile.level().isClientSide()
                || projectile
                        instanceof OwnerBoundProjectileEntity
                // what the tag names (a blaze's fireball among them) is taken by the guard, never turned back
                || projectile.getType().is(WhiteAlbumTags.IRREFLECTABLE)
                || !(event.getRayTraceResult()
                        instanceof EntityHitResult hit)
                || !(hit.getEntity()
                        instanceof LivingEntity user)) {
            return;
        }

        WhiteAlbumControllerEntity controller =
                WhiteAlbumAddon.controller(user);
        if (controller == null) {
            controller = WhiteAlbumControllerEntity.recalled(user);
        }
        if (controller == null
                || !controller.isGentlyWeepsActive()
                || StoppedTime.holds(user)) {
            return;
        }

        StandPower power = StandPower.get(user);
        if (power == null) {
            controller.setGentlyWeepsActive(false);
            return;
        }

        Vec3 incoming = projectile.getDeltaMovement();
        Vec3 reflected = incoming.lengthSqr() > 1.0E-6D
                ? incoming.scale(-1.0D)
                : user.getLookAngle().normalize().scale(
                        WhiteAlbumSpec.MIN_DEFLECT_SPEED);
        Vec3 direction = reflected.normalize();
        double clearance = Math.max(
                0.5D,
                user.getBbWidth() * 0.5D
                        + projectile.getBbWidth() * 0.5D
                        + 0.25D);
        Vec3 position = user.getEyePosition()
                .add(direction.scale(clearance));

        projectile.setOwner(user);
        projectile.setPos(position);
        projectile.setDeltaMovement(reflected);
        projectile.hasImpulse = true;
        projectile.hurtMarked = true;
        if (projectile
                instanceof ModdedProjectileEntity modded) {
            modded.setIsDeflected(reflected, position);
        }
        event.setCanceled(true);

        boolean paid = power.consumeStamina(
                WhiteAlbumSpec
                        .GENTLY_WEEPS_DEFLECT_STAMINA);
        if (!paid
                || !power.isStaminaInfinite()
                        && power.getStamina() <= 0.0F) {
            controller.setGentlyWeepsActive(false);
        }

        if (user instanceof ServerPlayer player) {
            player.playNotifySound(WhiteAlbumAddon.WA_DEFLECT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            player.playNotifySound(WhiteAlbumAddon.WA_GW.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    private static void refreshArmor(
            Player user,
            AttributeInstance armor) {
        if (armor == null) {
            return;
        }
        int equippedArmor = 0;
        for (ItemStack stack : user.getArmorSlots()) {
            if (stack.getItem() instanceof ArmorItem item) {
                equippedArmor += item.getDefense();
            }
        }
        double bonus = Math.min(
                WhiteAlbumSpec.MAX_ARMOR_BONUS,
                Math.max(
                        0.0D,
                        WhiteAlbumSpec.ARMOR_TARGET
                                - equippedArmor));
        armor.addOrUpdateTransientModifier(
                new AttributeModifier(
                        ARMOR_MODIFIER,
                        bonus,
                        AttributeModifier.Operation.ADD_VALUE));
    }

    private static void applyIceSpeed(Player user) {
        if (user.level()
                        .getBlockState(
                                user.blockPosition().below())
                        .is(WhiteAlbumTags.ICE_SPEED)
                || user.level()
                        .getBlockState(user.blockPosition())
                        .is(WhiteAlbumTags.ICE_LAYER_SPEED)) {
            WhiteAlbumEffects.iceSpeed(user);
        }
    }

    private static void applyAura(
            Player user,
            WhiteAlbumControllerEntity controller,
            boolean guarding) {
        // Owner, 2026-12-31: the cold around the suit rests in stopped time. Freezing by hand goes on.
        if (StoppedTime.isStillAround(user)) {
            return;
        }
        float size = StandUserSize.moveSizeScale(user);
        for (LivingEntity target :
                user.level().getEntitiesOfClass(
                        LivingEntity.class,
                        user.getBoundingBox().inflate(
                                WhiteAlbumSpec
                                        .AURA_SCAN_RADIUS * size),
                        target -> target.isAlive()
                                && !target.isRemoved()
                                && !StoppedTime.isStillAround(target))) {
            float distance = target.distanceTo(user) / size;
            if (distance
                            > WhiteAlbumSpec
                                    .AURA_EFFECT_RADIUS
                    || target == user) {
                continue;
            }
            if (!guarding && target.isOnFire()) {
                // 1.16 only left a burning target unfrozen; putting it out is the core's cold_douse, as for fire blocks
                if (rotp.core.api.interplay.InterplayConfig.enabled("cold_douse")) {
                    target.clearFire();
                }
                continue;
            }
            if (!guarding && WhiteAlbumAddon.controller(target) != null) {
                continue;
            }
            if (target.hasIndirectPassenger(user) || user.isAlliedTo(target) || target.isAlliedTo(user)) {
                continue;
            }
            int amplifier = guarding
                    ? Math.round(
                            4.0F
                                    - 2.0F
                                            * distance
                                            / 5.0F)
                    : Math.round(
                            2.0F - distance / 5.0F);
            WhiteAlbumEffects.freeze(user, target, WhiteAlbumSpec.AURA_EFFECT_TICKS, amplifier);
        }
    }

    private static void breakGuard(
            WhiteAlbumControllerEntity controller) {
        controller.breakStandBlocking(
                WhiteAlbumSpec.GUARD_BREAK_LOCK_TICKS);
    }

    // Donor blockDamage break tests in its order: over 15 after the living
    // flat reduction, then the Stand branch on what the living branch left.
    private static boolean guardBreaks(
            float amount,
            boolean livingAttacker,
            boolean standAttack,
            float multiplier) {
        if (livingAttacker) {
            amount = Math.max(
                    amount
                            - WhiteAlbumSpec
                                    .GUARD_FLAT_REDUCTION,
                    0.0F);
            if (amount
                    > WhiteAlbumSpec
                            .GUARD_BREAK_POST_REDUCTION_DAMAGE) {
                return true;
            }
        }
        return standAttack
                && amount
                        > multiplier
                                * WhiteAlbumSpec
                                        .GUARD_BREAK_POST_REDUCTION_DAMAGE;
    }

    // Donor blockDamage reductions in its order: the living flat cut, the
    // Stand cut scaled by the damage multiplier, then projectiles (reflected
    // ones to zero, irreflectable ones by the flat amount).
    private static float guardReduce(
            float amount,
            boolean livingAttacker,
            boolean standAttack,
            float multiplier,
            boolean projectile,
            boolean irreflectable) {
        if (livingAttacker) {
            amount = Math.max(
                    amount
                            - WhiteAlbumSpec
                                    .GUARD_FLAT_REDUCTION,
                    0.0F);
        }
        if (standAttack) {
            amount = Math.max(
                    amount
                            - multiplier
                                    * WhiteAlbumSpec
                                            .GUARD_FLAT_REDUCTION,
                    0.0F);
        }
        if (projectile) {
            amount = irreflectable
                    ? Math.max(
                            amount
                                    - WhiteAlbumSpec
                                            .GUARD_FLAT_REDUCTION,
                            0.0F)
                    : 0.0F;
        }
        return amount;
    }

    private static LivingEntity resolveLiving(Entity entity) {
        if (entity instanceof StandEntity stand) {
            return stand.getUser();
        }
        return entity instanceof LivingEntity living
                ? living
                : null;
    }
}
