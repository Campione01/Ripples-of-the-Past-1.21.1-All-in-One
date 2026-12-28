package rotp.addons.tomboftheboom;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.impl.stands.crazydiamond.CrazyDBloodCutterEntity;
import rotp.core.impl.stands.crazydiamond.DriedBloodDropsEffect;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.mechanics.ScreenSplashes;
import rotp.core.network.s2c.BloodParticlesPacket;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.DamageUtil;

/** Each caster tracks only the drops in their own StandPower. Cancelling magnetism leaves the stain alone. */
public final class Blood {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TombOfTheBoomAddon.MOD_ID);
    private static final Supplier<AttachmentType<Blood>> STATE = TYPES.register("blood_stains",
            () -> AttachmentType.builder(Blood::new).build());

    private final Map<UUID, Stain> stains = new HashMap<>();
    private long nextPassive;

    private Blood() {}

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener(EventPriority.LOWEST, Blood::hurt);
        game.addListener(EventPriority.LOWEST, Blood::bleeding);
        game.addListener(EventPriority.HIGH, Blood::tick);
        game.addListener(Blood::leave);
    }

    private static boolean source(LivingEntity user) {
        return user.level() instanceof ServerLevel && canBleed(user);
    }

    private static boolean canBleed(LivingEntity user) {
        return user.isAlive() && TombOfTheBoomAddon.hasStand(user)
                && StandPower.get(user).canUsePower() && JojoDefinitions.canBleed(user);
    }

    // Mirror BleedingEffect.bleed here. The core already handles the physical wound and its screen splash.
    private static void hurt(LivingDamageEvent.Post event) {
        LivingEntity user = event.getEntity();
        if (!source(user) || event.getNewDamage() < BloodConfig.damageThreshold.getAsDouble()) return;
        DamageSource damage = event.getSource();
        if (damage instanceof StandLinkDamageSource linked) damage = linked.actualSource;
        if ((damage.is(DamageTypeTags.BYPASSES_ARMOR) && !damage.is(DamageTypes.FALL))
                || damage.is(DamageTypeTags.IS_FIRE) || damage.is(Tags.DamageTypes.IS_MAGIC)
                || damage.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || damage.is(ModDamageTypes.PILLAR_MAN_ABSORPTION)) return;
        passive(user, event.getNewDamage() >= BloodConfig.heavyThreshold.getAsDouble());
    }

    private static void bleeding(MobEffectEvent.Added event) {
        MobEffectInstance added = event.getEffectInstance();
        if (!added.getEffect().is(ModStatusEffects.BLEEDING) || !source(event.getEntity())) return;
        MobEffectInstance old = event.getOldEffectInstance();
        if (old == null || added.getAmplifier() > old.getAmplifier()) passive(event.getEntity(), true);
    }

    private static void passive(LivingEntity user, boolean heavy) {
        Blood state = user.getData(STATE);
        long now = user.level().getGameTime();
        if (now < state.nextPassive) return;
        state.nextPassive = now + BloodConfig.passiveInterval.getAsInt();
        double radius = TombCombat.size(user, (heavy ? BloodConfig.heavyRadius : BloodConfig.normalRadius).getAsDouble());
        splash(user, radius, 0, heavy);
    }

    public static boolean active(LivingEntity user) {
        if (!source(user) || !payment(user, false, true)) return false;
        double radius = TombCombat.size(user, BloodConfig.activeRadius.getAsDouble());
        double reach = TombCombat.size(user, BloodConfig.activeReach.getAsDouble());
        ScreenSplashes.blood((ServerLevel) user.level(), user.getBoundingBox().getCenter(),
                Math.max(radius, reach), BloodConfig.activeHealth.get().floatValue(), user);
        user.level().playSound(null, user.blockPosition(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 0.75F);
        splash(user, radius, reach, true);
        return true;
    }

    public static boolean payVolley(LivingEntity user) {
        return source(user) && payment(user, true, true);
    }

    public static boolean affordsVolley(LivingEntity user) {
        return source(user) && payment(user, true, false);
    }

    public static boolean canPay(LivingEntity user, boolean volley) {
        return user != null && TombConfig.SPEC.isLoaded() && canBleed(user) && payment(user, volley, false);
    }

    private static boolean payment(LivingEntity user, boolean volley, boolean commit) {
        float gauge = (volley ? BloodConfig.volleyGauge : BloodConfig.activeGauge).get().floatValue();
        float health = (volley ? BloodConfig.volleyHealth : BloodConfig.activeHealth).get().floatValue();
        var vampire = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM);
        if (vampire.isPresent() && vampire.get().hasBlood(user, gauge)) {
            return !commit || vampire.get().consumeBlood(user, gauge);
        }
        float remaining = user.getHealth() - health;
        if (remaining < BloodConfig.healthReserve.getAsDouble()) return false;
        // Payment cannot recursively fire a second hurt splash, trigger thorns or be absorbed by armor.
        if (commit) user.setHealth(remaining);
        return true;
    }

    private static void splash(LivingEntity user, double radius, double reach, boolean heavy) {
        Vec3 center = user.getBoundingBox().getCenter();
        Vec3 look = user.getLookAngle();
        double cone = Math.cos(Math.toRadians(BloodConfig.coneDegrees.getAsDouble() / 2));
        double close = TombCombat.size(user, BloodConfig.closeRadius.getAsDouble());
        var candidates = user.level().getEntitiesOfClass(LivingEntity.class,
                user.getBoundingBox().inflate(Math.max(radius, reach)), target -> {
                    double distance = user.distanceToSqr(target);
                    Vec3 destination = target.getBoundingBox().getCenter();
                    if (distance > radius * radius && (distance > reach * reach
                            || look.dot(destination.subtract(center).normalize()) < cone)) return false;
                    return eligible(user, target) && user.level().clip(new ClipContext(center, destination,
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS;
                });
        candidates.sort(Comparator.comparingDouble((LivingEntity target) -> user.distanceToSqr(target))
                .thenComparingInt(LivingEntity::getId));
        int count = 0;
        for (LivingEntity target : candidates) {
            if (count >= TombConfig.maxMarks()) break;
            boolean concentrated = heavy && user.distanceToSqr(target) <= close * close;
            int stacks = (concentrated ? BloodConfig.closeStacks : BloodConfig.normalStacks).getAsInt();
            if (stain(user, target, stacks, BloodConfig.maxTier.getAsInt())) count++;
        }
    }

    private static boolean eligible(LivingEntity user, LivingEntity target) {
        if (!target.isAlive() || target.isSpectator() || target.level() != user.level()
                || !CrazyDBloodCutterEntity.canHaveBloodDropsOn(target, StandPower.get(user))) return false;
        LivingEntity body = StandUtil.getStandUser(target);
        return !TombCombat.protectedFromMob(user, body) && DamageUtil.isNotFriendlyFire(user, body)
                && !(body instanceof OwnableEntity pet && user.getUUID().equals(pet.getOwnerUUID()));
    }

    public static void smear(LivingEntity user, LivingEntity victim) {
        if (source(user) && (user.hasEffect(ModStatusEffects.BLEEDING)
                || user.getHealth() < user.getMaxHealth() * BloodConfig.smearHealthFraction.getAsDouble())
                && eligible(user, victim)) {
            stain(user, victim, BloodConfig.normalStacks.getAsInt(),
                    Math.min(BloodConfig.maxTier.getAsInt(), BloodConfig.smearCap.getAsInt()));
        }
    }

    /** The volley records the first confirmed shard hit per victim before calling this. */
    public static void volleyHit(LivingEntity user, LivingEntity victim) {
        if (source(user) && eligible(user, victim)) {
            stain(user, victim, BloodConfig.normalStacks.getAsInt(), BloodConfig.maxTier.getAsInt());
        }
    }

    private static boolean stain(LivingEntity user, LivingEntity target, int stacks, int cap) {
        if (PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.STATE)) return false;
        var effects = StandPower.get(user).userStandEffects;
        DriedBloodDropsEffect drops = effects.getOrCreateEffect(ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get(), target);
        if (drops.isStopped()) return false;
        if (drops.getTarget() != target) drops.setTargetEntity(target);
        if (drops.getTarget() != target) return false;
        int previous = tier(user, target);
        int next = Math.max(previous, Math.min(cap, previous + stacks));
        drops.removeOnUserLogout = true;
        drops.resetTicks();
        user.getData(STATE).stains.put(target.getUUID(), new Stain(drops, next));
        Magnetism.bloodMark(user, target);
        particles(user, target);
        return true;
    }

    public static void particles(LivingEntity from, LivingEntity to) {
        if (from.level() instanceof ServerLevel level && to.level() == level) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(from, new BloodParticlesPacket(
                    from.getBoundingBox().getCenter(), to.getBoundingBox().getCenter(), 0.375F, 10, from.getId()));
        }
    }

    public static int tier(LivingEntity user, LivingEntity target) {
        if (!user.hasData(STATE) || !user.isAlive() || !target.isAlive() || user.level() != target.level()) return 0;
        Stain stain = user.getData(STATE).stains.get(target.getUUID());
        return stain != null && stain.drops.getTarget() == target && stain.attached(StandPower.get(user)) ? stain.tier : 0;
    }

    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity user) || !user.hasData(STATE)) return;
        if (!user.isAlive() || !TombOfTheBoomAddon.hasStand(user)) {
            clear(user);
            return;
        }
        // Run before the core's normal-priority effect tick and before magnetic upkeep.
        if (TimeStopState.shouldFreezeOnServer(user) || EntityTimeRates.isPersonallyFrozen(user)) return;
        Blood state = user.getData(STATE);
        StandPower power = StandPower.get(user);
        state.stains.values().removeIf(stain -> stain.expired(power));
        if (state.stains.isEmpty() && user.level().getGameTime() >= state.nextPassive) user.removeData(STATE);
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity user && user.hasData(STATE)) clear(user);
    }

    private static void clear(LivingEntity user) {
        user.getData(STATE).stains.values().forEach(stain -> stain.drops.remove());
        user.removeData(STATE);
    }

    private static final class Stain {
        final DriedBloodDropsEffect drops;
        final int tier;
        final BloodClock clock = new BloodClock();

        Stain(DriedBloodDropsEffect drops, int tier) {
            this.drops = drops;
            this.tier = tier;
        }

        boolean attached(StandPower power) {
            return power != null && !drops.isStopped() && power.userStandEffects.getById(drops.getId()) == drops;
        }

        boolean expired(StandPower power) {
            if (!attached(power)) return true;
            LivingEntity target = drops.getTargetLiving();
            if (target != null && target.isAlive() && target.level() == power.getUser().level()) {
                if (!clock.tick(target.isInWaterOrBubble(), target.isInWaterOrRain())) {
                    // This caster owns a configurable clock. Keep the native timeout from shortening it.
                    drops.resetTicks();
                    return false;
                }
            }
            power.userStandEffects.removeEffect(drops);
            return true;
        }
    }
}
