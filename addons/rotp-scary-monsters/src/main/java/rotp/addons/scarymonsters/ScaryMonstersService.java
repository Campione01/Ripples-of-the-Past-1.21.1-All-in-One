package rotp.addons.scarymonsters;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import rotp.addons.scarymonsters.api.DinosaurTurnEvent;
import rotp.addons.scarymonsters.command.OrderAim;
import rotp.addons.scarymonsters.command.DinosaurCommand;
import rotp.addons.scarymonsters.command.OrderChoice;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Relation;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.StandingPlaces;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.DinosaurSources;
import rotp.addons.scarymonsters.network.ScaryMonstersStatePayload;
import rotp.addons.scarymonsters.object.ObjectRules;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.addons.scarymonsters.object.SourceClasses;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.skill.ChannelRules;
import rotp.addons.scarymonsters.skill.CostClass;
import rotp.addons.scarymonsters.skill.MakeDinosaurCosts;
import rotp.addons.scarymonsters.state.SkillDinosaurData;
import rotp.addons.scarymonsters.skill.MakeTarget;
import rotp.addons.scarymonsters.state.DinosaurChoices;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.addons.scarymonsters.state.ScaryMonstersState;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ScaryMonstersService {
    // Under these names saves up to R777 own the potion effects of the vision and the forms.
    private static final String FACET_VISION = "dynamic_vision";
    private static final String FACET_DRAGON = "dragon_form";
    private static final String FACET_DINOSAUR = "dinosaur_form";
    private static final String FACET_POSSESSION = ScaryPossessions.FACET;
    private static final ResourceLocation VISION_GIFTS = ScaryMonstersAddon.id(FACET_VISION);
    private static final ResourceLocation DRAGON_GIFTS = ScaryMonstersAddon.id(FACET_DRAGON);
    private static final ResourceLocation DINOSAUR_GIFTS = ScaryMonstersAddon.id(FACET_DINOSAUR);
    /** From one tick of the user to the next. */
    private static final int GIFT_TICKS = 2;
    private static final String OWNER_EPOCH = "ScaryOwnerEpoch";
    // The saved window written by ScaryInfections. Keep its clock and expiry authoritative.
    private static final String DINOSAURIFY_WINDOW = "ScaryMonstersDinosaurify";
    private static final String DINOSAURIFY_CLOSES = "ClosesAt";
    private static final String DINOSAURIFY_DURATION = "ArmedDuration";
    private static final ResourceLocation DRAGON_HEALTH =
            ScaryMonstersAddon.id("dragon_health");
    private static final ResourceLocation DINOSAUR_HEALTH =
            ScaryMonstersAddon.id("dinosaur_health");
    private static final double DRAGON_EXTRA_HEALTH = 10.0D;
    private static final double DINOSAUR_EXTRA_HEALTH = 30.0D;
    private static final float DYNAMIC_VISION_STAMINA_PER_TICK = 5.0F;
    private static final float DYNAMIC_VISION_COUNTER_STAMINA = 50.0F;
    private static final Set<UUID> COUNTERED_THIS_TICK = new HashSet<>();
    private static long counterTick = Long.MIN_VALUE;
    // 1.16 TailSweepAction.KNOCKED_DOWN_TARGETS / WAS_SWIMMING (server thread only)
    private static final int KNOCKDOWN_TICKS = 100;
    private static final Map<UUID, Integer> KNOCKED_DOWN = new HashMap<>();
    private static final Map<UUID, Boolean> WAS_SWIMMING = new HashMap<>();
    /** 1.16's camouflage reach, kept for the reveal and the stones of older saves. */
    private static final double LEGACY_CAMOUFLAGE_RANGE = 1000.0D;
    // Twice the dinosaur's 32-block follow range.

    private ScaryMonstersService() {}

    public static ScaryMonstersStandEntity activeStand(LivingEntity user) {
        StandPower power = user != null ? StandPower.get(user) : null;
        return power != null && power.hasPower() && power.isSummoned()
                && power.getPowerType() == ScaryMonstersAddon.SCARY_MONSTERS.get()
                && power.getSummonedStandEntity() instanceof ScaryMonstersStandEntity stand
                && stand.isAlive() ? stand : null;
    }

    // 1.16 TailSweepAction.standPerform after its heavy punch: 3 damage to
    // every living thing in sight within 3 of the Stand, flung away and up and
    // knocked down, and the heavy impact sound at the Stand.
    public static void tailSweep(ServerPlayer player, StandEntity stand) {
        for (LivingEntity target : targets(player.serverLevel(), stand, player, 3.0D)) {
            target.hurt(DamageUtil.make(
                    stand.level(), ModDamageTypes.STAND_ATTACK, stand, player), 3.0F);
            Vec3 away = target.position().subtract(stand.position()).normalize();
            target.setDeltaMovement(away.x * 2.0D, 1.2D, away.z * 2.0D);
            target.hurtMarked = true;
            knockDown(target);
        }
        double spread = 1.5D * StandUserSize.of(stand).moveSizeScale();
        player.serverLevel().sendParticles(
                ParticleTypes.SWEEP_ATTACK,
                stand.getX(), stand.getY() + 0.5D, stand.getZ(),
                16, spread, 0.5D, spread, 0.1D);
        player.serverLevel().playSound(
                null, stand.getX(), stand.getY(), stand.getZ(),
                ModSoundEvents.STAND_PUNCH_HEAVY.get(), stand.getSoundSource(), 1.0F, 1.0F);
    }

    // 1.16 SlashAction / FinisherPunchAction.standPerform after their heavy
    // punch: 20 (15 for the finisher, reach 4) to every living thing in
    // sight within 3 of the Stand, with bleeding; the finisher flings them
    // up and dashes its user forward.
    public static void slash(ServerPlayer player, StandEntity stand, boolean finisher) {
        double range = finisher ? 4.0D : 3.0D;
        float damage = finisher ? 15.0F : 20.0F;
        for (LivingEntity target : targets(player.serverLevel(), stand, player, range)) {
            target.hurt(DamageUtil.make(
                    stand.level(), ModDamageTypes.STAND_ATTACK, stand, player), damage);
            target.addEffect(new MobEffectInstance(
                    ScaryMonstersAddon.BLEEDING, 100, 0, false, false, true));
            if (finisher) {
                Vec3 away = target.position().subtract(player.position()).normalize();
                target.setDeltaMovement(away.x * 1.5D, 1.5D, away.z * 1.5D);
                target.hurtMarked = true;
            }
            player.serverLevel().sendParticles(
                    ParticleTypes.DAMAGE_INDICATOR,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5D,
                    target.getZ(), 40, 1.25D, 1.0D, 1.25D, 0.15D);
        }
        if (finisher) {
            // 1.16 set the dash on the client; sent straight there so the
            // server's own travel step does not decay the first tick
            Vec3 look = player.getLookAngle();
            player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), new Vec3(look.x * 2.5D, 0.3D, look.z * 2.5D)));
        }
        else {
            player.serverLevel().playSound(
                    null, stand.blockPosition(), ScaryMonstersAddon.SLASH_SOUND.get(),
                    SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    /**
     * 1.16 TailSweepAction.applyKnockdown: the target lies down (swimming pose)
     * for 100 ticks. A player is also stopped where it is (so it is not flung),
     * dismounted, and slowed, fatigued, blinded and made nauseous; a mob is
     * slowed and weakened and keeps its fling.
     */
    public static void knockDown(LivingEntity target) {
        // One the sweep killed is not laid down (its entry would outlive it)
        if (!target.isAlive()) return;
        UUID uuid = target.getUUID();
        if (target instanceof Player player) {
            WAS_SWIMMING.put(uuid, player.isSwimming());
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 10, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 100, 10, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0, false, false, true));
            player.setPose(Pose.SWIMMING);
            player.setSwimming(true);
            player.setDeltaMovement(0.0D, 0.0D, 0.0D);
            KNOCKED_DOWN.put(uuid, KNOCKDOWN_TICKS);
            if (player.isPassenger()) {
                player.stopRiding();
            }
        } else {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 9, false, false, true));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 2, false, false, true));
            target.setPose(Pose.SWIMMING);
            KNOCKED_DOWN.put(uuid, KNOCKDOWN_TICKS);
        }
    }

    /**
     * 1.16 TailSweepAction.tickKnockdowns. 1.16 KnockdownEvents ran it from
     * every living entity's tick and again from a player's, so a player counts
     * down twice a tick and gets up after 50 ticks, a mob after 100. While
     * down, a player keeps the pose and has its motion and inputs zeroed and
     * its flight cut; when it gets up its swimming state comes back and the
     * four effects go (where they are still the tail sweep's strength).
     */
    public static void tickKnockdowns(LivingEntity entity) {
        if (entity.level().isClientSide() || KNOCKED_DOWN.isEmpty()) return;
        UUID uuid = entity.getUUID();
        Integer remaining = KNOCKED_DOWN.get(uuid);
        if (remaining == null) return;
        // A dead or removed target's knockdown ends with it (a respawn or
        // relog keeps the UUID and must not come back down)
        if (!entity.isAlive()) {
            forgetKnockdown(uuid);
            return;
        }
        if (remaining > 0) {
            if (entity.getPose() != Pose.SWIMMING) {
                entity.setPose(Pose.SWIMMING);
            }
            if (entity instanceof Player player) {
                player.setSwimming(true);
                player.setDeltaMovement(0.0D, 0.0D, 0.0D);
                player.xxa = 0.0F;
                player.zza = 0.0F;
                player.yya = 0.0F;
                if (player.getAbilities().flying) {
                    // 1.16 cut flight on the server only; tell the client too
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                }
            }
            KNOCKED_DOWN.put(uuid, remaining - 1);
        } else {
            entity.setPose(Pose.STANDING);
            if (entity instanceof Player player) {
                player.setSwimming(WAS_SWIMMING.getOrDefault(uuid, false));
                endKnockdownEffect(player, MobEffects.MOVEMENT_SLOWDOWN, 10);
                endKnockdownEffect(player, MobEffects.DIG_SLOWDOWN, 10);
                endKnockdownEffect(player, MobEffects.BLINDNESS, 0);
                endKnockdownEffect(player, MobEffects.CONFUSION, 0);
            }
            forgetKnockdown(uuid);
        }
    }

    // Drops a knockdown without getting up: death, destroying removal, logout.
    public static void forgetKnockdown(UUID uuid) {
        KNOCKED_DOWN.remove(uuid);
        WAS_SWIMMING.remove(uuid);
    }

    // A new world starts with nobody knocked down.
    public static void clearKnockdowns() {
        KNOCKED_DOWN.clear();
        WAS_SWIMMING.clear();
    }

    public static boolean isKnockedDown(UUID uuid) {
        return KNOCKED_DOWN.containsKey(uuid);
    }

    /**
     * R773 Disabler SM2: gets a knocked-down target up as the countdown's end does (a mob is also let go of the slowness
     * and weakness the knockdown put on it, where they are still its strength).
     */
    static void endKnockdown(LivingEntity target) {
        if (target.level().isClientSide() || !KNOCKED_DOWN.containsKey(target.getUUID())) return;
        KNOCKED_DOWN.put(target.getUUID(), 0);
        tickKnockdowns(target);
        if (!(target instanceof Player)) {
            endKnockdownEffect(target, MobEffects.MOVEMENT_SLOWDOWN, 9);
            endKnockdownEffect(target, MobEffects.WEAKNESS, 2);
        }
    }

    private static void endKnockdownEffect(
            LivingEntity entity, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = entity.getEffect(effect);
        if (current != null && current.getAmplifier() == amplifier) {
            entity.removeEffect(effect);
        }
    }

    /**
     * What the vision and the forms make of their user while they are on: 1.16's effects at their levels, by nature and
     * no potion effects (the owner, 2026-12-31). Lent again on every tick of the user.
     */
    static void lendGifts(ServerPlayer player) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        if (state.dynamicVision()) {
            NativeGifts.lend(player, VISION_GIFTS, NativeGift.SPEED, 6, GIFT_TICKS);
        }
        if (state.dragonForm()) {
            NativeGifts.lend(player, DRAGON_GIFTS, NativeGift.SPEED, 3, GIFT_TICKS);
            NativeGifts.lend(player, DRAGON_GIFTS, NativeGift.JUMP, 3, GIFT_TICKS);
            NativeGifts.lend(player, DRAGON_GIFTS, NativeGift.RESISTANCE, 3, GIFT_TICKS);
        }
        if (state.dinosaurForm()) {
            NativeGifts.lend(player, DINOSAUR_GIFTS, NativeGift.SPEED, 3, GIFT_TICKS);
            NativeGifts.lend(player, DINOSAUR_GIFTS, NativeGift.JUMP, 3, GIFT_TICKS);
            NativeGifts.lend(player, DINOSAUR_GIFTS, NativeGift.RESISTANCE, 1, GIFT_TICKS);
        }
    }

    /**
     * Up to R777 the vision and the forms gave potion effects, and health that was not saved. A save made with one of
     * them on gets the new gifts first; then the old effects go, and what lay beneath them comes back.
     */
    static void takeOverOldEffectsOnLogin(ServerPlayer player) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        if (state.dragonForm()) applyHealthModifier(player, DRAGON_HEALTH, DRAGON_EXTRA_HEALTH);
        if (state.dinosaurForm()) applyHealthModifier(player, DINOSAUR_HEALTH, DINOSAUR_EXTRA_HEALTH);
        lendGifts(player);
        for (String facet : List.of(FACET_VISION, FACET_DRAGON, FACET_DINOSAUR)) {
            // the mounted form also owned invisibility, a form entered before R147 night vision
            for (Holder<MobEffect> effect : List.of(MobEffects.MOVEMENT_SPEED, MobEffects.JUMP,
                    MobEffects.DAMAGE_RESISTANCE, MobEffects.INVISIBILITY, MobEffects.NIGHT_VISION)) {
                state.restoreOwnedEffect(facet, player, effect);
            }
        }
        player.removeEffect(ScaryMonstersAddon.DRAGON_FORM);
        player.removeEffect(ScaryMonstersAddon.DINOSAUR_FORM);
    }

    public static void enableDynamicVision(ServerPlayer player) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        if (state.dynamicVision()) return;
        state.setDynamicVision(true);
        lendGifts(player);
        player.serverLevel().playSound(
                null, player.blockPosition(),
                ScaryMonstersAddon.DYNAMIC_VISION_SOUND.get(),
                SoundSource.PLAYERS, 1.0F, 1.0F);
        sync(player);
    }

    public static void disableDynamicVision(ServerPlayer player) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        if (!state.dynamicVision()) return;
        state.setDynamicVision(false);
        NativeGifts.takeBack(player, VISION_GIFTS);
        sync(player);
    }

    // 1.16 DynamicVisionEvents.onPlayerTick: the vision costs 5 stamina every tick and ends once less than that is left
    public static void tickDynamicVision(ServerPlayer player) {
        if (!ScaryMonstersAddon.state(player).dynamicVision()) return;
        StandPower power = StandPower.get(player);
        if (power == null) return;
        if (power.getStamina() < DYNAMIC_VISION_STAMINA_PER_TICK) {
            disableDynamicVision(player);
        } else {
            power.consumeStamina(DYNAMIC_VISION_STAMINA_PER_TICK, true);
        }
    }

    /**
     * 1.16 DynamicVisionEvents.onLivingHurt: while the vision is on, a melee hit on the user is cancelled and the Stand
     * strikes the attacker twice instead, if it is out, within 8 blocks of the attacker and 50 stamina is left. Each
     * attacker is countered at most once per tick. Returns whether the hit was countered (and must be cancelled).
     */
    public static boolean counterMeleeAttack(ServerPlayer player, DamageSource source) {
        if (!ScaryMonstersAddon.state(player).dynamicVision()) return false;
        // DamageUtil.getMeleeAttacker: an attacker that hit directly, not through a projectile
        if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) {
            return false;
        }
        long gameTime = player.level().getGameTime();
        if (counterTick != gameTime) {
            counterTick = gameTime;
            COUNTERED_THIS_TICK.clear();
        }
        if (COUNTERED_THIS_TICK.contains(attacker.getUUID())) return false;
        StandPower power = StandPower.get(player);
        if (power == null || power.getStamina() < DYNAMIC_VISION_COUNTER_STAMINA) return false;
        ScaryMonstersStandEntity stand = activeStand(player);
        if (stand == null || stand.distanceToSqr(attacker) > 64.0D
                * Mth.square(StandUserSize.of(stand).reachScale())) return false;
        power.consumeStamina(DYNAMIC_VISION_COUNTER_STAMINA);
        COUNTERED_THIS_TICK.add(attacker.getUUID());
        for (int hit = 0; hit < 2; hit++) {
            EntityActionInstance.standEntityAttack(
                    stand, attacker, stand.damageSources().mobAttack(stand), (float) stand.getAttackDamage());
        }
        Vec3 pos = attacker.position().add(0.0D, attacker.getBbHeight() * 0.5D, 0.0D);
        player.serverLevel().sendParticles(
                ParticleTypes.SWEEP_ATTACK, pos.x, pos.y, pos.z, 1, 0.2D, 0.2D, 0.2D, 0.0D);
        player.serverLevel().sendParticles(
                ParticleTypes.CRIT, pos.x, pos.y, pos.z, 10, 0.3D, 0.3D, 0.3D, 0.3D);
        return true;
    }

    /** Whether a ranged counter on a shot from this shooter would run now: everything but the conversion itself. */
    public static boolean rangedCounterReady(ServerPlayer player, LivingEntity shooter) {
        if (!ScaryMonstersAddon.state(player).dynamicVision() || !ScaryInfections.isArmed(player)
                || activeStand(player) == null) return false;
        StandPower power = StandPower.get(player);
        if (power == null || power.getStamina() < DYNAMIC_VISION_COUNTER_STAMINA) return false;
        return counterTick != player.level().getGameTime() || !COUNTERED_THIS_TICK.contains(shooter.getUUID());
    }

    public static boolean counterRangedAttack(ServerPlayer player, LivingEntity shooter, java.util.function.BooleanSupplier convert) {
        if (!rangedCounterReady(player, shooter)) return false;
        StandPower power = StandPower.get(player);
        long now = player.level().getGameTime();
        if (counterTick != now) {
            counterTick = now;
            COUNTERED_THIS_TICK.clear();
        }
        if (!COUNTERED_THIS_TICK.add(shooter.getUUID())) return false;
        boolean converted = false;
        try {
            converted = convert.getAsBoolean();
            if (converted) power.consumeStamina(DYNAMIC_VISION_COUNTER_STAMINA);
            return converted;
        } finally {
            if (!converted) COUNTERED_THIS_TICK.remove(shooter.getUUID());
        }
    }

    public static void recordDinosaurOwnerEpoch(ServerPlayer owner, ScaryDinosaurEntity dinosaur) {
        dinosaur.getPersistentData().putLong(OWNER_EPOCH, ScaryInfectionData.get(owner.serverLevel()).ownerEpoch(owner.getUUID()));
    }

    public static void enableDragonForm(ServerPlayer player) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        if (state.dragonForm()) return;
        if (state.dinosaurForm()) disableDinosaurForm(player, true);
        state.setDragonForm(true);
        applyHealthModifier(player, DRAGON_HEALTH, DRAGON_EXTRA_HEALTH);
        lendGifts(player);
        // 1.16 DragonAction: other players within 8 get slowness, weakness and
        // mining fatigue 255 (field_76421_d, field_76437_t, field_76419_f) for
        // 60 ticks, without particles. Owner 2026-11-24: the roar spares bosses;
        // it reaches every other creature (dragonIntimidatesMobs).
        for (LivingEntity other : player.serverLevel().getEntitiesOfClass(
                LivingEntity.class,
                player.getBoundingBox().inflate(8.0D * StandUserSize.stand(player).moveSizeScale()),
                entity -> entity != player && entity.isAlive() && isIntimidatedBy(player, entity))) {
            other.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 255, false, false, true));
            other.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 255, false, false, true));
            other.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 60, 255, false, false, true));
        }
        player.serverLevel().playSound(
                null, player.blockPosition(), ScaryMonstersAddon.DRAGON_TRANSFORM.get(),
                SoundSource.PLAYERS, 1.0F, 1.0F);
        sync(player);
    }

    static boolean isIntimidatedBy(ServerPlayer user, LivingEntity entity) {
        if (ScaryBosses.isBoss(entity) || entity instanceof StandEntity) return false;
        if (entity instanceof Player) return true;
        return ScaryMonstersConfig.DRAGON_INTIMIDATES_MOBS.get() && !(entity instanceof ArmorStand)
                && !(entity instanceof ScaryDinosaurEntity dinosaur && user.getUUID().equals(dinosaur.getOwnerUuid()));
    }

    public static void disableDragonForm(ServerPlayer player) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        if (!state.dragonForm()) return;
        state.setDragonForm(false);
        NativeGifts.takeBack(player, DRAGON_GIFTS);
        removeHealthModifier(player, DRAGON_HEALTH);
        sync(player);
    }

    /**
     * 1.16 DinosaurFormAction put no dinosaur in the world: the player walks as itself and every client draws it as a
     * dinosaur (DinoFormMorphHandler, here {@code client.DinosaurFormMorph}). The port's ridden dinosaur could
     * neither be steered nor kept from being dismounted.
     */
    public static void enableDinosaurForm(ServerPlayer player) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        if (state.dinosaurForm() || !attachDinosaurForm(player)) return;
        if (state.dragonForm()) disableDragonForm(player);
        applyHealthModifier(player, DINOSAUR_HEALTH, DINOSAUR_EXTRA_HEALTH);
        player.setHealth(player.getMaxHealth());
        state.setDinosaurForm(true);
        lendGifts(player);
        DinosaurParts.refresh(player);
        // 1.16 DINOSAUR_FORM standSound plus DinosaurFormAction's world sound at the player
        ScaryMonstersStandEntity stand = activeStand(player);
        if (stand != null) {
            StandUtil.playStandEntitySound(stand, ScaryMonstersAddon.DINOSAURIFY_VOICE, 1.0F, 1.0F);
        }
        player.serverLevel().playSound(
                null, player.blockPosition(), ScaryMonstersAddon.DINOSAURIFY_VOICE.get(),
                SoundSource.VOICE, 1.0F, 1.0F);
        sync(player);
    }

    public static void disableDinosaurForm(ServerPlayer player, boolean discard) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        boolean clearedForm = PlayerForms.clear(player, ScaryMonstersAddon.DINOSAUR_FORM_SOURCE);
        if (!state.dinosaurForm() && state.controlledDinosaur() == null && !clearedForm) return;
        // A form saved by a build that still mounted the player on a dinosaur
        if (state.controlledDinosaur() != null) {
            Entity entity = player.serverLevel().getEntity(state.controlledDinosaur());
            if (entity instanceof ScaryDinosaurEntity dinosaur) {
                player.stopRiding();
                if (discard) dinosaur.discard();
                else dinosaur.setPlayerControlled(false);
            }
        }
        state.setControlledDinosaur(null);
        state.setDinosaurForm(false);
        DinosaurParts.refresh(player);
        NativeGifts.takeBack(player, DINOSAUR_GIFTS);
        removeHealthModifier(player, DINOSAUR_HEALTH);
        sync(player);
    }

    public static boolean canEnableDinosaurForm(ServerPlayer player) {
        return PlayerForms.form(player).map(form -> ScaryMonstersAddon.DINOSAUR_FORM_SOURCE.equals(form.source())).orElse(true);
    }

    static void recoverDinosaurFormOnLogin(ServerPlayer player) {
        var state = ScaryMonstersAddon.state(player);
        if (state.controlledDinosaur() != null || state.dinosaurForm() && (!ScaryMonstersAddon.isUser(player) || !attachDinosaurForm(player))) {
            disableDinosaurForm(player, false);
        } else if (state.dinosaurForm()) {
            DinosaurParts.refresh(player);
        }
    }

    private static boolean attachDinosaurForm(ServerPlayer player) {
        return PlayerForms.set(player, new PlayerForms.Form(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE,
                ScaryMonstersAddon.DINOSAUR.get(), false, false));
    }

    public static void armDinosaurify(ServerPlayer owner) {
        ScaryMonstersStandEntity stand = activeStand(owner);
        if (stand == null || !ScaryInfections.arm(owner)) return;
        CompoundTag window = owner.getPersistentData().getCompound(DINOSAURIFY_WINDOW);
        long closesAt = window.getLong(DINOSAURIFY_CLOSES);
        long duration = closesAt - owner.serverLevel().getServer().overworld().getGameTime();
        window.putLong(DINOSAURIFY_DURATION, duration);
        ScaryMonstersStatePayload.syncArmedVirus(owner, closesAt, duration);
        StandUtil.playStandEntitySound(stand, ScaryMonstersAddon.DINOSAURIFY_VOICE, 1.0F, 1.0F);
    }

    static boolean canConvert(UUID owner, LivingEntity target) {
        return target.isAlive() && isEligibleVirusTarget(owner, target);
    }

    static boolean isEligibleVirusTarget(UUID owner, LivingEntity target) {
        return !owner.equals(target.getUUID())
                && !(target instanceof StandEntity) && !(target instanceof ScaryDinosaurEntity)
                && !ScaryBosses.isBoss(target)
                && !(target instanceof ServerPlayer player && ScaryPossessions.occupied(player));
    }

    /** The virus (owner: 「轉化恐龍為同體型隨機」): a random kind of the source's size class and body family. */
    public static void convert(UUID owner, LivingEntity target) {
        if (!(target.level() instanceof ServerLevel)) return;
        convert(owner, target, DinosaurKinds.pickRandom(KindList.LIVING, DinosaurSources.body(target),
                DinosaurSources.size(target), target.getRandom()), true, null);
    }

    public static EntityType<? extends ScaryDinosaurEntity> dinosaurType(Body body) {
        return switch (body) {
            case FLYING -> ScaryMonstersAddon.FLYING_DINOSAUR.get();
            case AQUATIC -> ScaryMonstersAddon.AQUATIC_DINOSAUR.get();
            case GROUND -> ScaryMonstersAddon.DINOSAUR.get();
        };
    }

    public static void convert(UUID owner, LivingEntity target, DinosaurKind kind) {
        convert(owner, target, kind, false, null);
    }

    /** A creature into a dinosaur; {@code skill}: Make Dinosaur's classes, whose caps count it (the virus: null). */
    private static void convert(UUID owner, LivingEntity target, DinosaurKind kind, boolean virus,
            @Nullable Set<CostClass> skill) {
        if (!(target.level() instanceof ServerLevel level) || !canConvert(owner, target)) return;
        ScaryDinosaurEntity dinosaur = dinosaurType(kind.body()).create(level);
        if (dinosaur == null) return;
        dinosaur.moveTo(target.position());
        dinosaur.setOwnerUuid(owner);
        // owner 2026-11-25: the virus's dinosaurs are weaker, a converted player's never
        dinosaur.setVirusMade(virus && !(target instanceof ServerPlayer));
        dinosaur.setSourceClasses(SourceClasses.ofEntity(target));
        ScaryInfectionData infections = ScaryInfectionData.get(level);
        dinosaur.getPersistentData().putLong(OWNER_EPOCH, infections.ownerEpoch(owner));
        dinosaur.initializeFromSource(target, kind);
        if (target instanceof ServerPlayer player) {
            if (!level.addFreshEntity(dinosaur)) return;
            if (!ScaryPossessions.begin(player, dinosaur, owner)) {
                dinosaur.discard();
                return;
            }
        }
        else {
            CompoundTag source = ObjectSources.captureEntity(level, target);
            if (source == null) return;
            dinosaur.setSourceEntityNbt(source);
            dinosaur.setCustomName(target.getCustomName());
            if (!level.addFreshEntity(dinosaur)) return;
            // not the game's conversion event: on it others take what the target wears, and that is in its source as well
            DinosaurTurnEvent.tell(target, dinosaur);
            target.discard();
        }
        if (skill != null) SkillDinosaurData.get(level).add(dinosaur.getUUID(), owner, skill);
        level.sendParticles(
                ParticleTypes.POOF,
                dinosaur.getX(), dinosaur.getY(), dinosaur.getZ(),
                30, 1.0D, dinosaur.getBbHeight(), 1.0D, 0.0D);
    }


    /**
     * 1.16 DinosaurifyRevertAction / TargetHighlightHandler: the dinosaur nearest along the look vector, within 80
     * blocks and 3 blocks of that line. 1.16 dinosaur form put no dinosaur in the world, so the dinosaurs players
     * ride in that form here are no candidates. Runs on the server for the revert and on the client for its marker.
     */
    @Nullable
    public static ScaryDinosaurEntity lookedAtDinosaur(LivingEntity user) {
        Vec3 eye = user.getEyePosition();
        Vec3 look = user.getLookAngle().normalize();
        ScaryDinosaurEntity best = null;
        double nearest = Double.MAX_VALUE;
        for (ScaryDinosaurEntity dinosaur : user.level().getEntitiesOfClass(
                ScaryDinosaurEntity.class,
                user.getBoundingBox().inflate(80.0D),
                entity -> entity.isAlive() && !entity.isPlayerControlled())) {
            Vec3 to = dinosaur.position().subtract(eye);
            double along = to.dot(look);
            if (along <= 0.0D || along > 80.0D || along > nearest) continue;
            if (to.subtract(look.scale(along)).lengthSqr() <= 9.0D) {
                nearest = along;
                best = dinosaur;
            }
        }
        return best;
    }

    public static void revertLookedAtDinosaur(ServerPlayer owner) {
        ScaryDinosaurEntity best = lookedAtDinosaur(owner);
        if (ScaryInfections.revertLookedAt(owner, best) || best == null) return;
        if (best.getPossessedPlayerUuid() != null) {
            ServerPlayer player = owner.server.getPlayerList()
                    .getPlayer(best.getPossessedPlayerUuid());
            if (player != null) {
                releasePossessedPlayer(player, best);
                best.discard();
            }
            return;
        }
        restoreCreatureDinosaur(best);
    }

    public static void restoreOwnedCreaturesOnDeath(ServerPlayer owner) {
        UUID ownerId = owner.getUUID();
        ScaryInfectionData infections = ScaryInfectionData.get(owner.serverLevel());
        infections.advanceOwnerEpoch(ownerId);
        for (ServerLevel level : owner.server.getAllLevels()) {
            List<Entity> owned = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ScaryDinosaurEntity dinosaur && !dinosaur.isPlayerControlled()
                        && ownerId.equals(dinosaur.getOwnerUuid())) {
                    owned.add(dinosaur);
                } else if (entity instanceof ItemEntity stone && ownerId.equals(camouflagedOwner(stone))) {
                    owned.add(stone);
                }
            }
            for (Entity entity : owned) {
                if (entity instanceof ScaryDinosaurEntity dinosaur) cureDinosaur(dinosaur);
                else revertCamouflagedDinosaur((ItemEntity) entity, level);
            }
        }

        ScaryPossessions.releaseOwned(owner);
    }

    public static boolean cureDinosaur(ScaryDinosaurEntity dinosaur) {
        if (!(dinosaur.level() instanceof ServerLevel) || dinosaur.isRemoved() || dinosaur.isPlayerControlled()) {
            return false;
        }
        if (dinosaur.isAttackBorn()) {
            dinosaur.discardConsumedSource();
            return true;
        }
        if (dinosaur.getPossessedPlayerUuid() == null) return restoreCreatureDinosaur(dinosaur);
        onPossessedDinosaurTerminal(dinosaur, null);
        dinosaur.discard();
        return true;
    }

    public static boolean revertDinosaurAfterOwnerDeath(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        UUID owner = dinosaur.getOwnerUuid();
        if (owner == null || dinosaur.isPlayerControlled()) return false;
        ScaryInfectionData data = ScaryInfectionData.get(level);
        if (data.ownerEpoch(owner) <= dinosaur.getPersistentData().getLong(OWNER_EPOCH)) return false;
        if (dinosaur.getPossessedPlayerUuid() == null
                && dinosaur.getPersistentData().getBoolean("PossessionTracked")) {
            dinosaur.discard();
            return true;
        }
        return cureDinosaur(dinosaur);
    }

    @Nullable
    private static UUID camouflagedOwner(ItemEntity stone) {
        CompoundTag snapshot = stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
        return snapshot.hasUUID("OwnerUUID") && !snapshot.getBoolean("PlayerControlled")
                ? snapshot.getUUID("OwnerUUID") : null;
    }

    public static void revertStoneAfterOwnerDeath(ItemEntity stone, ServerLevel level) {
        UUID owner = camouflagedOwner(stone);
        if (owner == null) return;
        CompoundTag snapshot = stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
        ScaryInfectionData data = ScaryInfectionData.get(level);
        if (data.ownerEpoch(owner) > snapshot.getCompound("NeoForgeData").getLong(OWNER_EPOCH)) {
            revertCamouflagedDinosaur(stone, level);
        }
    }

    private static void revertCamouflagedDinosaur(ItemEntity stone, ServerLevel level) {
        CompoundTag snapshot = stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
        if (snapshot.hasUUID("PossessedPlayerUUID") && snapshot.hasUUID("UUID")) {
            ScaryPossessions.releaseStone(stone, false);
            stone.discard();
        } else if (restoreSource(level, snapshot, stone)) {
            stone.getPersistentData().remove(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
            stone.discard();
        }
    }

    @Nullable
    static ServerPlayer revertDinosaur(ScaryDinosaurEntity dinosaur) {
        if (!(dinosaur.level() instanceof ServerLevel level)) return null;
        UUID captive = dinosaur.getPossessedPlayerUuid();
        if (captive == null) {
            restoreCreatureDinosaur(dinosaur);
            return null;
        }
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(captive);
        if (player != null && ScaryPossessions.releaseDinosaur(dinosaur, player, null)) {
            dinosaur.discard();
            return player;
        }
        return null;
    }

    @Nullable
    static ServerPlayer releaseCamouflagedCaptive(ItemEntity stone, Predicate<UUID> ownerEnds) {
        if (!(stone.level() instanceof ServerLevel level)) return null;
        CompoundTag snapshot = stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
        if (!snapshot.hasUUID("PossessedPlayerUUID") || !snapshot.hasUUID("UUID") || snapshot.getBoolean("PlayerControlled")
                || !ownerEnds.test(snapshot.hasUUID("OwnerUUID") ? snapshot.getUUID("OwnerUUID") : null)) {
            return null;
        }
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(snapshot.getUUID("PossessedPlayerUUID"));
        if (player != null && ScaryPossessions.releaseStone(stone, false)) {
            stone.getPersistentData().remove(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
            stone.discard();
            return player;
        }
        return null;
    }

    private static boolean restoreCreatureDinosaur(ScaryDinosaurEntity dinosaur) {
        if (!(dinosaur.level() instanceof ServerLevel level)
                || dinosaur.isRemoved()) {
            return false;
        }
        if (!SourcePose.leaveSource(dinosaur) && !SourcePose.lostSource(dinosaur)
                && !restoreSource(level, sourceOf(dinosaur), dinosaur)) return false;
        dinosaur.discard();
        return true;
    }

    private static boolean restoreCreature(ServerLevel level, CompoundTag source, Entity from) {
        if (source.isEmpty()) return false;
        Entity original = ObjectSources.returnEntity(level, source, from.position(), entity -> true);
        if (original == null) return false;
        DinosaurTurnEvent.tell(from, original);
        return true;
    }

    public static void releasePossessedPlayer(ServerPlayer player, ScaryDinosaurEntity dinosaur) {
        ScaryPossessions.releaseDinosaur(dinosaur, player, null);
    }

    @Nullable
    public static PlayerVessels.Binding trackLoadedPossession(ScaryDinosaurEntity dinosaur) {
        return ScaryPossessions.track(dinosaur);
    }

    public static void onPossessedDinosaurTerminal(ScaryDinosaurEntity dinosaur, @Nullable DamageSource fatalSource) {
        ScaryPossessions.releaseDinosaur(dinosaur, null, fatalSource);
    }

    public static void onCamouflageStoneDestroyed(ItemEntity stone) {
        ScaryPossessions.releaseStone(stone, true);
    }

    public static void recoverPossessionOnLogin(ServerPlayer player) {
        ScaryPossessions.login(player);
    }

    /** What Make Dinosaur did, for the message its user sees. */
    public enum Made { CREATURE, OBJECT, NOTHING, GATE, CAP, PLAYER, ALREADY_DINOSAUR, REFUSED }

    /**
     * Make Dinosaur (製造恐龍, owner 2026-11-25) at once, without its channel (MakeDinosaurChannel): what the user aims at
     * becomes the kind he chose for its size class - any creature under its gate (design 0.6.4: the gates replace the
     * neutral-only rule), a non-living entity, a block with a block entity - or, aiming at nothing, the block-entity item
     * in his off hand. Players stay the virus's. A refusal goes to the user as its reason.
     */
    public static Made makeDinosaur(ServerPlayer user) {
        MakeTarget target = aim(user, Math.max(4.0D, user.blockInteractionRange()));
        Made refused = refusal(user, target);
        if (refused != null) return refused;
        return make(user, target, costClasses(user, target));
    }

    /** What Make Dinosaur aims at within the reach: the entity under the crosshair, else the block, else the off hand. */
    public static MakeTarget aim(ServerPlayer user, double reach) {
        ServerLevel level = user.serverLevel();
        Vec3 eyes = user.getEyePosition();
        Vec3 look = user.getLookAngle();
        Vec3 end = eyes.add(look.scale(reach));
        BlockHitResult block = level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                user));
        double blockDistance = block.getType() == HitResult.Type.MISS ? reach * reach
                : block.getLocation().distanceToSqr(eyes);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(user, eyes, end,
                user.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0D),
                entity -> !entity.isSpectator() && entity.isPickable() && entity.isAlive() && !(entity instanceof StandEntity),
                blockDistance);
        if (entityHit != null) {
            Entity entity = entityHit.getEntity();
            if (entity instanceof LivingEntity living && !(entity instanceof ArmorStand)) {
                if (living instanceof Player) return new MakeTarget.Refused(Made.PLAYER, null);
                if (living instanceof ScaryDinosaurEntity) {
                    return new MakeTarget.Refused(Made.ALREADY_DINOSAUR, null);
                }
                if (!canConvert(user.getUUID(), living)) {
                    return new MakeTarget.Refused(Made.REFUSED,
                            ScaryBosses.isBoss(living) ? ObjectRules.Refusal.BOSS : null);
                }
                return new MakeTarget.Creature(living);
            }
            ObjectRules.Refusal refusal = ObjectRules.entity(entity);
            return refusal == ObjectRules.Refusal.NONE ? new MakeTarget.Thing(entity)
                    : new MakeTarget.Refused(Made.REFUSED, refusal);
        }
        if (block.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = block.getBlockPos();
            BlockState state = level.getBlockState(pos);
            ObjectRules.Refusal refusal = ObjectRules.block(level, pos, state, user);
            if (refusal == ObjectRules.Refusal.NONE) return new MakeTarget.Placed(pos, state);
            return new MakeTarget.Refused(refusal == ObjectRules.Refusal.NOT_AN_OBJECT ? Made.NOTHING : Made.REFUSED, refusal);
        }
        ItemStack held = user.getOffhandItem();
        ObjectRules.Refusal refusal = ObjectRules.item(held);
        if (refusal == ObjectRules.Refusal.NONE) return new MakeTarget.Carried(held);
        return new MakeTarget.Refused(refusal == ObjectRules.Refusal.NOT_AN_OBJECT ? Made.NOTHING : Made.REFUSED, refusal);
    }

    /**
     * Why Make Dinosaur may not take the target now - its refusal, a creature above its gate, or a class at its cap -
     * sent to the user; null when it may.
     */
    @Nullable
    public static Made refusal(ServerPlayer user, MakeTarget target) {
        if (target instanceof MakeTarget.Refused refused) {
            refuse(user, refused.made(), refused.refusal());
            return refused.made();
        }
        if (target instanceof MakeTarget.Creature creature) {
            LivingEntity living = creature.living();
            ScaryDinosaurType size = DinosaurSources.size(living);
            if (!ChannelRules.gateMet(size, living.getHealth(), living.getMaxHealth())) {
                user.displayClientMessage(Component.translatable("scary_monsters.make_dinosaur.refused.gate",
                        Math.round(ChannelRules.settings(size).gate().get() * 100.0D)), true);
                return Made.GATE;
            }
        }
        Component full = MakeDinosaurCosts.capRefusal(user, costClasses(user, target));
        if (full != null) {
            user.displayClientMessage(full, true);
            return Made.CAP;
        }
        return null;
    }

    /** The target's cost and cap classes (design 0.6.4), with ride-flight by the kind the user chose for it. */
    public static Set<CostClass> costClasses(ServerPlayer user, MakeTarget target) {
        ServerLevel level = user.serverLevel();
        ScaryDinosaurType size = size(user, target);
        KindList list = target instanceof MakeTarget.Creature ? KindList.LIVING : KindList.OBJECT;
        Set<SourceClass> sources;
        Body body = Body.GROUND;
        if (target instanceof MakeTarget.Creature creature) {
            sources = SourceClasses.ofEntity(creature.living());
            body = DinosaurSources.body(creature.living());
        }
        else if (target instanceof MakeTarget.Thing thing) {
            sources = SourceClasses.ofEntity(thing.entity());
            body = DinosaurSources.objectBody(thing.entity());
        }
        else if (target instanceof MakeTarget.Placed placed) {
            sources = SourceClasses.ofBlock(level, placed.pos(), placed.state());
        }
        else {
            sources = SourceClasses.ofItem(((MakeTarget.Carried) target).held().copyWithCount(1));
        }
        ResourceLocation chosen = user.getData(ScaryMonstersAddon.CHOICES).get(list, size, body);
        return MakeDinosaurCosts.classesOf(list, size, sources, chosen != null ? DinosaurKinds.get(false, chosen) : null);
    }

    /** Whether an object target is uncommon, which costs more (rare and epic ones are refused before). */
    public static boolean uncommon(MakeTarget target) {
        ItemStack stack = target instanceof MakeTarget.Placed placed ? new ItemStack(placed.state().getBlock().asItem())
                : target instanceof MakeTarget.Carried carried ? carried.held()
                : target instanceof MakeTarget.Thing thing ? thing.entity().getPickResult() : null;
        return stack != null && !stack.isEmpty() && stack.getRarity() == net.minecraft.world.item.Rarity.UNCOMMON;
    }

    /** The target's size class: a creature's by its health, an object's by its box. */
    public static ScaryDinosaurType size(ServerPlayer user, MakeTarget target) {
        if (target instanceof MakeTarget.Creature creature) return DinosaurSources.size(creature.living());
        if (target instanceof MakeTarget.Thing thing) {
            return ObjectSources.size(thing.entity().getBbWidth(), thing.entity().getBbHeight());
        }
        AABB shape = target instanceof MakeTarget.Placed placed
                ? ObjectSources.box(user.serverLevel(), placed.pos(), placed.state())
                : ObjectSources.box(((MakeTarget.Carried) target).held().copyWithCount(1));
        return ObjectSources.size((float) Math.max(shape.getXsize(), shape.getZsize()), (float) shape.getYsize());
    }

    /** Makes the target into the kind the user chose for it (the end of the channel, or at once). */
    public static Made make(ServerPlayer user, MakeTarget target, Set<CostClass> classes) {
        ServerLevel level = user.serverLevel();
        Vec3 look = user.getLookAngle();
        DinosaurChoices choices = user.getData(ScaryMonstersAddon.CHOICES);
        if (target instanceof MakeTarget.Creature creature) {
            LivingEntity living = creature.living();
            if (!canConvert(user.getUUID(), living)) return Made.NOTHING;
            ScaryDinosaurType size = DinosaurSources.size(living);
            Body family = DinosaurSources.body(living);
            convert(user.getUUID(), living, DinosaurKinds.pickChosen(choices.get(KindList.LIVING, size, family),
                    KindList.LIVING, family, size, living.getRandom()), false, classes);
            return living.isRemoved() ? Made.CREATURE : Made.NOTHING;
        }
        if (target instanceof MakeTarget.Thing thing) {
            Entity entity = thing.entity();
            if (entity.isRemoved() || TargetContacts.owner(entity) != entity) return Made.NOTHING;
            entity.ejectPassengers();
            CompoundTag source = ObjectSources.captureEntity(level, entity);
            if (source == null) return Made.NOTHING;
            ScaryDinosaurEntity dinosaur = makeObject(user, choices, classes, entity.position(), entity.getBbWidth(),
                    entity.getBbHeight(), DinosaurSources.objectBody(entity), d -> {
                        d.setSourceEntityNbt(source);
                        d.setObjectSource(ObjectSources.ENTITY, new CompoundTag());
                        d.setCustomName(entity.getCustomName());
                        d.setMaterialColor(ObjectSources.materialColor(entity));
                        d.setSourceClasses(SourceClasses.ofEntity(entity));
                    });
            if (dinosaur == null) return Made.NOTHING;
            DinosaurTurnEvent.tell(entity, dinosaur);
            ObjectSources.removeEntity(entity);
            return Made.OBJECT;
        }
        if (target instanceof MakeTarget.Placed placed) {
            BlockPos pos = placed.pos();
            BlockState state = level.getBlockState(pos);
            if (!state.is(placed.state().getBlock())) return Made.NOTHING;
            CompoundTag source = ObjectSources.captureBlock(level, pos, state);
            if (source == null) return Made.NOTHING;
            AABB shape = ObjectSources.box(level, pos, state);
            ScaryDinosaurEntity dinosaur = makeObject(user, choices, classes, Vec3.atBottomCenterOf(pos),
                    (float) Math.max(shape.getXsize(), shape.getZsize()), (float) shape.getYsize(), Body.GROUND,
                    d -> {
                        d.setObjectSource(ObjectSources.BLOCK, source);
                        d.setMaterialColor(ObjectSources.materialColor(level, pos, state));
                        d.setSourceClasses(SourceClasses.ofBlock(level, pos, state));
                    });
            if (dinosaur == null) return Made.NOTHING;
            DinosaurTurnEvent.tellBlockTurned(pos, dinosaur);
            ObjectSources.removeBlock(level, pos, state);
            return Made.OBJECT;
        }
        if (!(target instanceof MakeTarget.Carried)) return Made.NOTHING;
        ItemStack held = user.getOffhandItem();
        if (ObjectRules.item(held) != ObjectRules.Refusal.NONE) return Made.NOTHING;
        ItemStack one = held.copyWithCount(1);
        CompoundTag source = ObjectSources.captureItem(level, one);
        if (source == null) return Made.NOTHING;
        AABB shape = ObjectSources.box(one);
        ScaryDinosaurEntity dinosaur = makeObject(user, choices, classes,
                user.position().add(look.x * 1.5D, 0.0D, look.z * 1.5D),
                (float) Math.max(shape.getXsize(), shape.getZsize()), (float) shape.getYsize(), Body.GROUND,
                d -> {
                    d.setObjectSource(ObjectSources.ITEM, source);
                    d.setMaterialColor(ObjectSources.materialColor(one));
                    d.setSourceClasses(SourceClasses.ofItem(one));
                    Vec3 feet = StandingPlaces.find(level, d, d.getDimensions(d.getPose()), d.position(),
                            user.getY(), 3, 3, 3);
                    if (feet != null) d.moveTo(feet);
                });
        if (dinosaur == null) return Made.NOTHING;
        DinosaurTurnEvent.tellCarriedItemTurned(user, dinosaur);
        held.shrink(1);
        return Made.OBJECT;
    }

    private static Made refuse(ServerPlayer user, Made made, @Nullable ObjectRules.Refusal refusal) {
        String key = refusal != null ? refusal.translationKey()
                : "scary_monsters.make_dinosaur.refused." + made.name().toLowerCase(java.util.Locale.ROOT);
        user.displayClientMessage(Component.translatable(key), true);
        return made;
    }

    /** A non-living source's dinosaur: the user's chosen object kind for the source's size, there, owned by him. */
    @Nullable
    private static ScaryDinosaurEntity makeObject(ServerPlayer user, DinosaurChoices choices, Set<CostClass> skill,
            Vec3 position, float width, float height, Body body,
            java.util.function.Consumer<ScaryDinosaurEntity> source) {
        ServerLevel level = user.serverLevel();
        ScaryDinosaurType size = ObjectSources.size(width, height);
        DinosaurKind kind = DinosaurKinds.pickChosen(choices.get(KindList.OBJECT, size, body), KindList.OBJECT, body,
                size, user.getRandom());
        ScaryDinosaurEntity dinosaur = dinosaurType(kind.body()).create(level);
        if (dinosaur == null) return null;
        dinosaur.moveTo(position.x, position.y, position.z, user.getYRot() + 180.0F, 0.0F);
        dinosaur.setOwnerUuid(user.getUUID());
        dinosaur.getPersistentData().putLong(OWNER_EPOCH, ScaryInfectionData.get(level).ownerEpoch(user.getUUID()));
        dinosaur.initialize(size, kind, width, height);
        source.accept(dinosaur);
        if (!level.addFreshEntity(dinosaur)) return null;
        SkillDinosaurData.get(level).add(dinosaur.getUUID(), user.getUUID(), skill);
        level.sendParticles(ParticleTypes.POOF, dinosaur.getX(), dinosaur.getY(), dinosaur.getZ(), 30, 0.5D,
                dinosaur.getBbHeight() * 0.5D, 0.5D, 0.0D);
        return dinosaur;
    }

    /**
     * Brings a dinosaur's source back where it stands: a creature or entity from its NBT, a block to the nearest free
     * spot, a carried item to its owner. False when it cannot come back; the dinosaur then stays.
     *
     * @param from the dinosaur itself, or the stone it lies in
     */
    private static boolean restoreSource(ServerLevel level, CompoundTag dinosaur, Entity from) {
        Vec3 position = from.position();
        CompoundTag object = dinosaur.getCompound(ScaryDinosaurEntity.OBJECT_SOURCE);
        String kind = object.getString("Kind");
        UUID owner = dinosaur.hasUUID("OwnerUUID") ? dinosaur.getUUID("OwnerUUID") : null;
        if (ObjectSources.BLOCK.equals(kind)) return ObjectSources.placeBlock(level, object.getCompound("Data"), position);
        if (ObjectSources.ITEM.equals(kind)) return ObjectSources.returnItem(level, object.getCompound("Data"), position, owner);
        return restoreCreature(level, dinosaur.getCompound("SourceEntityNBT"), from);
    }

    /** What restoreSource reads, taken from a live dinosaur: its sources and its owner. */
    private static CompoundTag sourceOf(ScaryDinosaurEntity dinosaur) {
        CompoundTag tag = new CompoundTag();
        if (dinosaur.hasObjectSource()) tag.put(ScaryDinosaurEntity.OBJECT_SOURCE, dinosaur.getObjectSource());
        tag.put("SourceEntityNBT", dinosaur.getSourceEntityNbt());
        if (dinosaur.getOwnerUuid() != null) tag.putUUID("OwnerUUID", dinosaur.getOwnerUuid());
        return tag;
    }

    /** A killed object dinosaur (coordinator's call, owner's Q3): what its object drops when mined, contents included. */
    public static void dropObject(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        CompoundTag object = dinosaur.getObjectSource();
        String kind = object.getString("Kind");
        if (ObjectSources.BLOCK.equals(kind)) {
            ObjectSources.breakBlock(level, object.getCompound("Data"), dinosaur.position());
        } else if (ObjectSources.ITEM.equals(kind)) {
            ItemStack stack = ObjectSources.item(level, object.getCompound("Data"));
            if (!stack.isEmpty()) dinosaur.spawnAtLocation(stack);
        } else if (ObjectSources.ENTITY.equals(kind)) {
            Entity entity = ObjectSources.returnEntity(level, dinosaur.getSourceEntityNbt(), dinosaur.position(),
                    loaded -> true);
            if (entity != null) ObjectSources.breakEntity(level, entity);
        }
    }

    /**
     * The camouflage slot (owner 2026-11-25, in place of 1.16's every dinosaur within 1000 blocks turned to stone): the
     * user's nearest own dinosaur small enough to hide goes to the block or non-living entity he aims at and hides in it,
     * on the core's Disguise order with the server's numbers. Its refusal goes to the user.
     */
    public static void disguiseDinosaur(ServerPlayer owner) {
        if (OrderChoice.useDisguiseSlot(owner)) return;
        ServerLevel level = owner.serverLevel();
        OrderParam place = OrderAim.hidingPlace(owner);
        Vec3 at = place != null ? OrderAim.where(level, place) : null;
        if (place == null || at == null) {
            owner.displayClientMessage(Component.translatable("scary_monsters.disguise.no_place"), true);
            return;
        }
        ScaryDinosaurEntity hider = null;
        for (ScaryDinosaurEntity dinosaur : level.getEntitiesOfClass(ScaryDinosaurEntity.class,
                new AABB(at, at).inflate(CreatureOrders.MAX_PARAM_DISTANCE),
                d -> d.isAlive() && !d.isPlayerControlled() && owner.getUUID().equals(d.getOwnerUuid())
                        && CreatureDisguise.fits(d) && CreatureDisguise.hidingPlace(d) == null)) {
            if (hider == null || dinosaur.distanceToSqr(at) < hider.distanceToSqr(at)) hider = dinosaur;
        }
        if (hider == null) {
            owner.displayClientMessage(Component.translatable("scary_monsters.disguise.no_dinosaur"), true);
            return;
        }
        DinosaurCommand.tellRefusal(owner, CreatureOrders.issue(owner, hider, CoreOrders.DISGUISE.get(), place));
    }

    /**
     * The reveal slot: every own dinosaur hiding, or on its way to hide, comes out and acts by its rules (the core's
     * reveal). A camouflage stone of the 1.16 kind (an older save) turns back into its dinosaur as before, now only the
     * user's own or an ownerless one. How many came out; with none the user is told so.
     */
    public static int revealDinosaurs(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        int revealed = 0;
        for (ScaryDinosaurEntity dinosaur : level.getEntitiesOfClass(ScaryDinosaurEntity.class,
                owner.getBoundingBox().inflate(LEGACY_CAMOUFLAGE_RANGE),
                d -> d.isAlive() && owner.getUUID().equals(d.getOwnerUuid()))) {
            if (SourcePose.reveal(dinosaur)) {
                revealed++;
                continue;
            }
            if (CreatureDisguise.reveal(dinosaur)) revealed++;
        }
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class,
                owner.getBoundingBox().inflate(LEGACY_CAMOUFLAGE_RANGE),
                entity -> entity.isAlive() && entity.getPersistentData().contains(ScaryDinosaurEntity.CAMOUFLAGE_TAG)
                        && ownOrOwnerlessStone(entity, owner))) {
            if (ScaryDinosaurEntity.revertFromBlock(item, level)) revealed++;
        }
        if (revealed == 0) owner.displayClientMessage(Component.translatable("scary_monsters.disguise.none_hiding"), true);
        return revealed;
    }

    private static boolean ownOrOwnerlessStone(ItemEntity stone, ServerPlayer player) {
        CompoundTag snapshot = stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
        return !snapshot.hasUUID("OwnerUUID") || player.getUUID().equals(snapshot.getUUID("OwnerUUID"));
    }

    /**
     * A dinosaur sprung from its hiding place (the core's Disguise order ended TRIGGERED): a kind that hunts goes for the
     * nearest one who sprang it - a player who is no friend, or a monster or a hostile being within the core's trigger
     * range of the place - never a boss; a kind that hunts nothing is left to its rules.
     */
    public static void ambush(ScaryDinosaurEntity dinosaur, OrderParam place) {
        if (!dinosaur.getKind().instinct().active() || !(dinosaur.level() instanceof ServerLevel level)) return;
        AABB box;
        if (place.shape() == OrderParam.Shape.ENTITY) {
            Entity hidingIn = place.resolveEntity(level);
            if (hidingIn == null) return;
            box = hidingIn.getBoundingBox();
        } else if (place.shape() == OrderParam.Shape.POSITION) {
            box = new AABB(place.blockPos());
        } else {
            return;
        }
        Vec3 centre = box.getCenter();
        LivingEntity foe = null;
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, box.inflate(CreatureDisguise.TRIGGER_RANGE),
                other -> other != dinosaur && other.isAlive() && !other.isSpectator() && !ScaryBosses.isBoss(other)
                        && springs(dinosaur, other))) {
            if (foe == null || other.distanceToSqr(centre) < foe.distanceToSqr(centre)) foe = other;
        }
        if (foe != null) dinosaur.setTarget(foe);
    }

    // the core's trigger rule (DisguiseOrder): a player who is no friend, or a monster or a HOSTILE mob
    private static boolean springs(ScaryDinosaurEntity dinosaur, LivingEntity other) {
        Relation relation = CreatureBonds.relation(dinosaur, other);
        if (relation == Relation.SELF || relation.isFriendly()) return false;
        if (other instanceof Player player) return !player.isCreative();
        return other instanceof Mob && (other instanceof Enemy || relation == Relation.HOSTILE);
    }

    public static void cleanupAll(ServerPlayer player) {
        cleanupAll(player, false);
    }

    public static void cleanupOnLogout(ServerPlayer player) {
        // Logout is not reversion: the forced target stays bound to its dinosaur.
        ScaryPossessions.leaving(player);
        cleanupAll(player, true);
    }

    private static void cleanupAll(ServerPlayer player, boolean preservePossession) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        disableDinosaurForm(player, true);
        disableDragonForm(player);
        disableDynamicVision(player);
        if (!preservePossession && state.ownsFacet(FACET_POSSESSION)) {
            state.restoreOwnedEffect(
                    FACET_POSSESSION, player, MobEffects.INVISIBILITY);
        }
        state.clearAllExceptFacet(preservePossession ? FACET_POSSESSION : null);
        sync(player);
    }

    public static void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                player, ScaryMonstersStatePayload.from(player));
        syncDinosaurify(player);
    }

    private static void syncDinosaurify(ServerPlayer player) {
        if (!ScaryMonstersAddon.isUser(player) || !ScaryInfections.isArmed(player)) {
            ScaryMonstersStatePayload.syncArmedVirus(player, 0, 0);
            return;
        }
        CompoundTag window = player.getPersistentData().getCompound(DINOSAURIFY_WINDOW);
        long duration = window.contains(DINOSAURIFY_DURATION, Tag.TAG_LONG)
                ? window.getLong(DINOSAURIFY_DURATION)
                : ScaryMonstersConfig.ARMED_WINDOW_TICKS.get() + (long) StandPower.get(player).getResolveLevel()
                        * ScaryMonstersConfig.RESOLVE_WINDOW_TICKS.get();
        ScaryMonstersStatePayload.syncArmedVirus(player, window.getLong(DINOSAURIFY_CLOSES), duration);
    }

    // 1.16: every living thing but the user within range of the Stand
    // that the Stand can see.
    private static List<LivingEntity> targets(
            ServerLevel level,
            StandEntity stand,
            ServerPlayer player,
            double range) {
        return level.getEntitiesOfClass(
                LivingEntity.class,
                stand.getBoundingBox().inflate(range * StandUserSize.of(stand).moveSizeScale()),
                entity -> entity != player && entity != stand && entity.isAlive()
                        && stand.hasLineOfSight(entity));
    }

    // Saved with the player: a load reads the health after the attributes and would cut it to a human's 20.
    private static void applyHealthModifier(
            LivingEntity entity, ResourceLocation id, double amount) {
        AttributeInstance health = entity.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) return;
        health.addOrReplacePermanentModifier(new AttributeModifier(
                id, amount, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeHealthModifier(
            LivingEntity entity, ResourceLocation id) {
        AttributeInstance health = entity.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.removeModifier(id);
            entity.setHealth(Math.min(entity.getHealth(), entity.getMaxHealth()));
        }
    }
}
