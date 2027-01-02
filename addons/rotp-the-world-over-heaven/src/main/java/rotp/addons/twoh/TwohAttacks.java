package rotp.addons.twoh;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.addons.twoh.TwohLightningBolt.ClusterCast;
import rotp.addons.twoh.fx.DarkFogFxOptions;
import rotp.addons.twoh.fx.ErosionWispFxOptions;
import rotp.addons.twoh.fx.WhirlwindFxOptions;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.BlinkLanding;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.impl.stands.theworld.TimeStopBlinkAbility;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.subsystems.target.StandPrecisionRay;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import static rotp.addons.twoh.TwohTuning.*;

public final class TwohAttacks {
    private static final DeferredRegister<AbilityType<?>> ABILITIES = DeferredRegister.create(
            JojoRegistries.ABILITY_TYPES_REG_KEY, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(
            Registries.MOB_EFFECT, TheWorldOverHeavenAddon.MOD_ID);

    public static final DeferredHolder<AbilityType<?>, AbilityType<TakedownAbility>> TAKEDOWN =
            registerAbility("takedown", TakedownAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<RushAbility>> RUSH_ATTACK =
            registerAbility("rush_attack", RushAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<TwohKnifeAttack>> KNIFE_ATTACK =
            registerAbility("knife_attack", (type, id) -> new TwohKnifeAttack(type, id, false));
    public static final DeferredHolder<AbilityType<?>, AbilityType<TwohKnifeAttack>> KNIFE_VOLLEY =
            registerAbility("knife_volley", (type, id) -> new TwohKnifeAttack(type, id, true));
    public static final DeferredHolder<AbilityType<?>, AbilityType<CastAbility>> DARK_ENERGY =
            registerAbility("dark_energy", (type, id) -> darkAbility(type, id, false));
    public static final DeferredHolder<AbilityType<?>, AbilityType<CastAbility>> DARK_TORNADO =
            registerAbility("dark_tornado", (type, id) -> darkAbility(type, id, true));
    public static final DeferredHolder<AbilityType<?>, AbilityType<LightningAbility>> LIGHTNING_STRIKE =
            registerAbility("lightning_strike", LightningAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<CastAbility>> WHIRLWIND =
            registerAbility("whirlwind", TwohAttacks::whirlwindAbility);
    public static final DeferredHolder<MobEffect, MobEffect> VULNERABLE = EFFECTS.register(
            "vulnerable", () -> new MobEffect(MobEffectCategory.HARMFUL, 0x9E3644) {});

    private static final ResourceKey<DamageType> LIGHTNING_DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("lightning_strike"));
    static final ResourceKey<DamageType> WHIRLWIND_DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("whirlwind"));
    private static final float WHIRLWIND_RADIUS = 2.0F;
    private static final float WHIRLWIND_DAMAGE = 6.0F;
    private static final double WHIRLWIND_AIM_RANGE = 24.0;
    private static final int WHIRLWIND_LEAD_TICKS = 10;
    private static final int WHIRLWIND_LIVE_TICKS = 20;
    private static final int WHIRLWIND_COOLDOWN = 240;
    private static final double FX_RANGE_SQUARED = 64 * 64;
    private static final DustParticleOptions RED_ENERGY = new DustParticleOptions(new Vector3f(0.7F, 0.04F, 0.1F), 1.2F);
    private static final DustParticleOptions DARK_ENERGY_PARTICLE =
            new DustParticleOptions(new Vector3f(0.19F, 0.025F, 0.26F), 1.2F);

    private TwohAttacks() {}

    private static <A extends Ability> DeferredHolder<AbilityType<?>, AbilityType<A>> registerAbility(
            String name, BiFunction<AbilityType<A>, AbilityId, A> factory) {
        return ABILITIES.register(name, key -> new AbilityType<>(key, factory));
    }

    public static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
        EFFECTS.register(modBus);
        TwohKnifeAttack.register(modBus);
        TwohCombat.register(modBus);
        NeoForge.EVENT_BUS.addListener(TwohAttacks::onDamage);
        NeoForge.EVENT_BUS.addListener(TwohAttacks::onLightningDamage);
    }

    public static boolean isChargingLightning(LivingEntity user) {
        StandPower power = StandPower.get(user);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        return activeStand(user, stand)
                && LivingComponentAction.getCurEntityAction(stand) instanceof LightningAction action
                && action.getPhase() == ActionPhase.WINDUP;
    }

    private static void onDamage(LivingDamageEvent.Pre event) {
        if (event.getEntity().hasEffect(VULNERABLE) && event.getNewDamage() > 0) {
            event.setNewDamage(event.getNewDamage() * VULNERABLE_DAMAGE_MULTIPLIER);
        }
    }

    static boolean activeStand(@Nullable LivingEntity user, @Nullable StandEntity stand) {
        if (user == null || !user.isAlive() || user.isSpectator() || stand == null || !stand.isAlive()
                || stand.getUser() != user || stand.level() != user.level() || !TheWorldOverHeavenAddon.isTwoh(user)) {
            return false;
        }
        StandPower power = StandPower.get(user);
        return power != null && power.getSummonedStandEntity() == stand;
    }

    static ConditionCheck requiresTWOH(Power<?> context, ConditionCheck check) {
        if (!check.isPositive()) {
            return check;
        }
        return ConditionCheck.noMessage(context instanceof StandPower power
                && activeStand(power.getUser(), power.getSummonedStandEntity()));
    }

    static boolean canAffect(StandEntity stand, LivingEntity target) {
        return target != stand && target != stand.getUser() && target.level() == stand.level()
                && target.isAlive() && !target.isSpectator() && stand.canAttackEntity(target);
    }

    private static ActionTarget lookTarget(LivingEntity aim, StandEntity stand, double reach, PerceptionBlockers.Sight sight) {
        Vec3 eyes = aim.getEyePosition();
        Predicate<Entity> valid = target -> target instanceof LivingEntity living && canAffect(stand, living)
                && living.getBoundingBox().distanceToSqr(eyes) <= reach * reach
                && !PerceptionBlockers.isBlocked(aim, living, sight);
        return lookTarget(aim, stand, reach, valid);
    }

    private static ActionTarget lookTarget(LivingEntity aim, StandEntity stand, double reach, Predicate<Entity> valid) {
        if (StandEntityPunchAbility.aimAssist(stand.getUser())) {
            return StandPrecisionRay.trace(aim, stand, reach, 0.0, false, true, valid);
        }
        return StandPrecisionRay.crosshair(aim, stand, reach, false, true, valid);
    }

    @Nullable
    static LivingEntity lookedAt(LivingEntity aim, StandEntity stand, double reach) {
        Entity target = lookTarget(aim, stand, reach, PerceptionBlockers.Sight.AIM).getMainEntity();
        return target instanceof LivingEntity living ? living : null;
    }

    static boolean allowsBlockEffects(Level level, LivingEntity stand) {
        return level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && EventHooks.canEntityGrief(level, stand);
    }

    static void launch(LivingEntity target, Vec3 from, float strength, float pitch, float fallbackYaw) {
        Float yaw = TimeStopBlinkAbility.getFacingYaw(target.position(), from);
        DamageUtil.knockback3d(target, strength, pitch, yaw == null ? fallbackYaw : yaw);
    }

    private static List<LivingEntity> targetsAround(ServerLevel level, StandEntity stand, Vec3 center, double radius) {
        double radiusSqr = radius * radius;
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                target -> canAffect(stand, target) && target.getBoundingBox().distanceToSqr(center) <= radiusSqr);
    }

    static void sendFx(ServerLevel level, ParticleOptions options, Vec3 at) {
        for (var viewer : level.players()) {
            if (viewer.distanceToSqr(at) <= FX_RANGE_SQUARED) {
                level.sendParticles(viewer, options, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
        }
    }

    static void sendErosionWisp(LivingEntity victim, @Nullable LivingEntity eroder, boolean corpse) {
        if (victim.level() instanceof ServerLevel level) {
            int eroderId = eroder != null && eroder.level() == level ? eroder.getId() : -1;
            sendFx(level, new ErosionWispFxOptions(eroderId, corpse), victim.position());
        }
    }

    private static boolean areaTarget(StandEntity stand, LivingEntity target) {
        return canAffect(stand, target) && !(target instanceof Player player && player.isCreative())
                && !CreatureBonds.isBondedTo(target, stand.getUser().getUUID());
    }

    @Nullable
    static Vec3 aimedGround(ServerLevel level, LivingEntity aim, double reach) {
        Vec3 start = aim.getEyePosition();
        Vec3 end = start.add(aim.getLookAngle().scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, aim));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
    }

    private static int corpseCooldown(Power<?> context, int ticks) {
        return context instanceof StandPower power && ticks > 0
                ? TwohCorpsePower.of(power.getUser()).cooldownTicks(ticks) : ticks;
    }

    public static final class TakedownAbility extends StandEntityHeavyPunchAbility {
        public TakedownAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
            createActionObj = TakedownAction::new;
            standAutoSummonMode(AutoSummonMode.DISABLED);
            initIsFinisher("heavy_punch");
            detachedPunchKnockback();
            recoveryPhaseEntryTiming();
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            return requiresTWOH(context, super.checkSpecificConditions(context));
        }

        @Override
        public int getCooldown(Power<?> context, int ticksHeld) {
            return corpseCooldown(context, super.getCooldown(context, ticksHeld));
        }

        @Override
        public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
            return ActionAnimIdentifier.getOrCreate("takedown", false);
        }
    }

    private static final class TakedownAction extends StandEntityHeavyPunchAbility.StandEntityHeavyPunch {
        private TakedownAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            super.onActionSet(previous);
            if (!level().isClientSide() && !isRestoringInputLifecycle()
                    && getPerformer() instanceof StandEntity stand && activeStand(getPowerUser(), stand)) {
                LivingEntity user = getPowerUser();
                TwohVoice.trigger(user, TwohVoice.Trigger.TAKEDOWN, lookedAt(
                        stand.aimsWithoutUser() ? stand : user, stand, stand.getMaxRange()));
            }
        }

        @Override
        public void actionPerformStart() {
            if (level().isClientSide() || getPerformer() instanceof StandEntity stand && activeStand(getPowerUser(), stand)) {
                super.actionPerformStart();
            }
        }

        @Override
        protected void addKnockback(DamageSource source) {
            DamageSourceModified modified = (DamageSourceModified) source;
            modified.jojo_ripples$modifyKnockback(TAKEDOWN_KNOCKBACK, 1.0F);
            modified.jojo_ripples$knockbackXRot(TAKEDOWN_PITCH);
        }

        @Override
        protected Holder<SoundEvent> getHeavyPunchImpactSound(ActionTarget target) {
            return target.getType() == ActionTarget.TargetType.ENTITY
                    ? ModSoundEvents.THE_WORLD_PUNCH_HEAVY_ENTITY : ModSoundEvents.THE_WORLD_PUNCH_HEAVY;
        }

        @Override
        protected void hitEntity(ActionTarget target, Level level, StandEntity stand,
                DamageSource source, float damage, float explosionRadius) {
            if (target.getMainEntity() instanceof LivingEntity living) {
                if (!canAffect(stand, living)) {
                    return;
                }
                damage = DamageUtil.addArmorPiercing(damage, (float) stand.getAttackDamage() * TAKEDOWN_ARMOR_PIERCING, living, source);
            }
            super.hitEntity(target, level, stand, source, damage, 0);
        }

        @Override
        protected void afterHeavyPunchHit(StandEntity stand, LivingEntity target, DamageSource source,
                float amount, boolean hurt) {
            if (hurt && target.isAlive() && level() instanceof ServerLevel server) {
                target.addEffect(new MobEffectInstance(ModStatusEffects.STUN, TAKEDOWN_STUN_TICKS), stand);
                Vec3 center = target.getBoundingBox().getCenter();
                server.sendParticles(RED_ENERGY, center.x, center.y, center.z, 16, 0.4, 0.3, 0.4, 0.06);
                server.sendParticles(ParticleTypes.SMOKE, center.x, center.y, center.z, 9, 0.3, 0.2, 0.3, 0.04);
            }
        }

        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand,
                DamageSource source, float damage, float explosionRadius) {
            if (allowsBlockEffects(level, stand) && level.getBlockState(target.getBlockPos()).getDestroySpeed(
                    level, target.getBlockPos()) >= 0) {
                super.hitBlock(target, level, stand, source, damage, explosionRadius);
            }
        }
    }

    public static final class RushAbility extends StandEntityBarrageAbility {
        public RushAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, RushAction::new);
            standAutoSummonMode(AutoSummonMode.DISABLED);
            cooldown(RUSH_COOLDOWN, 0);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            return requiresTWOH(context, super.checkSpecificConditions(context));
        }

        @Override
        public boolean isHoldAction() {
            return false;
        }

        @Override
        public boolean isActionHeld(EntityActionInstance action) {
            return false;
        }

        @Override
        public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
            super.initActionFromConfig(action, level, user, performer);
            action.phasesLength.put(ActionPhase.WINDUP, RUSH_WINDUP);
            action.phasesLength.put(ActionPhase.PERFORM, RUSH_PERFORM_TICKS);
            action.phasesLength.put(ActionPhase.RECOVERY, RUSH_RECOVERY);
        }

        @Override
        public int getCooldown(Power<?> context, int ticksHeld) {
            return corpseCooldown(context, super.getCooldown(context, ticksHeld));
        }

        @Override
        public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
            return ActionAnimIdentifier.getOrCreate("rush_attack", false);
        }
    }

    private static final class RushAction extends StandEntityBarrageAbility.StandEntityBarrage {
        private RushAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public boolean isHoldTypeStandAction() {
            return false;
        }

        @Override
        protected boolean shouldPlayBarrageCry(Level level, StandEntity stand) {
            return false;
        }

        @Override
        protected void onBarrageSet(Level level, StandEntity stand) {
            LivingEntity user = getPowerUser();
            if (!level.isClientSide() && !isRestoringInputLifecycle() && activeStand(user, stand)) {
                TwohVoice.trigger(user, TwohVoice.Trigger.RUSH, lookedAt(
                        stand.aimsWithoutUser() ? stand : user, stand, RUSH_DASH_DISTANCE + RUSH_SHOCKWAVE_REACH));
            }
        }

        @Override
        public void updateStandOffset(StandEntity stand) {
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel server) || user == null || !stand.isFollowingUser()
                    || getPhase() == ActionPhase.RECOVERY) {
                return;
            }
            Vec3 eyes = user.getEyePosition();
            Vec3 facing = Vec3.directionFromRotation(0, user.getYHeadRot());
            Vec3 end = eyes.add(facing.scale(RUSH_DASH_DISTANCE));
            HitResult wall = server.clip(new ClipContext(eyes, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
            double offset = Math.max(0, Math.min(RUSH_DASH_DISTANCE, eyes.distanceTo(wall.getLocation()) - 0.45));
            _setStandOffset(stand, new Vec3(0, 0, offset), StandOffsetFromUser.Rotations.HEAD, false, false);
        }

        @Override
        public void actionTick() {
            if (!(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            LivingEntity user = getPowerUser();
            int tick = (int) getPhaseTick();
            if (getPhase() == ActionPhase.WINDUP && level() instanceof ServerLevel && activeStand(user, stand)
                    && stand.isManuallyControlled()) {
                Vec3 move = stand.getLookAngle().scale(RUSH_DASH_DISTANCE / RUSH_WINDUP);
                if (stand.position().add(move).distanceToSqr(user.position()) <= Mth.square(stand.getMaxRange())
                        && level().noCollision(stand, stand.getBoundingBox().move(move))) {
                    stand.move(MoverType.SELF, move);
                }
            }

            boolean finalHit = tick == RUSH_PERFORM_TICKS - 1;
            hitsThisTick = getPhase() == ActionPhase.PERFORM && (tick % RUSH_HIT_INTERVAL == 0 || finalHit) ? 1 : 0;
            stand.setBarrageHitsThisTick(hitsThisTick);
            if (hitsThisTick == 0 || !(level() instanceof ServerLevel server) || !activeStand(user, stand)) {
                return;
            }
            Vec3 eyes = stand.getEyePosition();
            ActionTarget target = lookTarget(stand, stand, RUSH_SHOCKWAVE_REACH,
                    part -> TargetContacts.owner(part) instanceof LivingEntity body && canAffect(stand, body)
                            && part.getBoundingBox().distanceToSqr(eyes) <= Mth.square(RUSH_SHOCKWAVE_REACH)
                            && !PerceptionBlockers.isBlocked(stand, body, PerceptionBlockers.Sight.AIM));
            Vec3 pulse = eyes.add(stand.getLookAngle().scale(1.25));
            server.sendParticles(ParticleTypes.SWEEP_ATTACK, pulse.x, pulse.y, pulse.z, 1, 0, 0, 0, 0);
            if (target.getMainEntity() instanceof LivingEntity living && canAffect(stand, living)) {
                stand.turnTowardsStrike(target);
                DamageSource damage = makeBarrageDamageSource(stand, living);
                float amount = StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision());
                if (standEntityAttack(stand, target.getEntity(), damage, amount)) {
                    if (finalHit && living.isAlive()) {
                        launch(living, stand.position(), RUSH_KNOCKBACK, RUSH_LAUNCH_PITCH, stand.getYRot());
                        living.addEffect(new MobEffectInstance(VULNERABLE, RUSH_VULNERABLE_TICKS), user);
                    }
                    StandUtil.playStandEntitySound(stand, ModSoundEvents.THE_WORLD_PUNCH_BARRAGE, 1, 1);
                }
                addBarrageFinisher(stand, damage);
            }
        }
    }

    public static class CastAbility extends StandEntityAbility {
        private final ActionAnimIdentifier animation;

        protected CastAbility(AbilityType<?> type, AbilityId id,
                Function<EntityActionType, ? extends EntityActionInstance> factory,
                String animation, StandPart part, int windup, int perform, int recovery, int cooldown) {
            super(type, id, factory);
            this.animation = ActionAnimIdentifier.getOrCreate(animation, false);
            usageGroup = AbilityUsageGroup.COMBAT;
            standAutoSummonMode(AutoSummonMode.DISABLED);
            partsRequired(part);
            setDefaultPhaseLength(ActionPhase.WINDUP, windup);
            setDefaultPhaseLength(ActionPhase.PERFORM, perform);
            setDefaultPhaseLength(ActionPhase.RECOVERY, recovery);
            if (cooldown > 0) {
                cooldown(cooldown, 0);
            }
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            return requiresTWOH(context, super.checkSpecificConditions(context));
        }

        @Override
        public int getCooldown(Power<?> context, int ticksHeld) {
            return corpseCooldown(context, super.getCooldown(context, ticksHeld));
        }

        @Override
        public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
            return animation;
        }
    }

    private static CastAbility darkAbility(AbilityType<?> type, AbilityId id, boolean tornado) {
        return new CastAbility(type, id, ability -> new DarkAction(ability, tornado),
                "dark_energy_cast", StandPart.ARMS, DARK_WINDUP,
                DARK_TRAVEL_TICKS + (tornado ? DARK_TORNADO_DELAY : 0), DARK_RECOVERY,
                tornado ? DARK_TORNADO_COOLDOWN : DARK_ENERGY_COOLDOWN);
    }

    private static final Set<DarkAction> ACTIVE_DARK_FIELDS = Collections.newSetFromMap(new WeakHashMap<>());

    private static final Set<LightningAction> ACTIVE_LIGHTNING_FIELDS = Collections.newSetFromMap(new WeakHashMap<>());

    private static final Set<WhirlwindAction> ACTIVE_WHIRLWINDS = Collections.newSetFromMap(new WeakHashMap<>());

    /** Stops the fields in the region that this Return to Zero may stop, see {@link ZeroingContest}. */
    public static Set<UUID> stopFieldsIn(ServerLevel level, AABB region, LivingEntity requiem) {
        Set<UUID> affected = new HashSet<>();
        var fields = ACTIVE_DARK_FIELDS.iterator();
        while (fields.hasNext()) {
            DarkAction field = fields.next();
            if (field.level() == level && field.getPhase() == ActionPhase.PERFORM && field.overlaps(region)
                    && ZeroingContest.mayStop(requiem, field.casterId, () -> ZeroingContest.reaches(requiem, field::comesTo))) {
                field.fieldStopped = true;
                affected.add(field.casterId);
                fields.remove();
            }
        }
        var lightning = ACTIVE_LIGHTNING_FIELDS.iterator();
        while (lightning.hasNext()) {
            LightningAction field = lightning.next();
            UUID caster = field.getPowerUser().getUUID();
            if (field.strikes(level, region)
                    && ZeroingContest.mayStop(requiem, caster, () -> ZeroingContest.reaches(requiem, box -> field.strikes(level, box)))) {
                field.cast = null;
                affected.add(caster);
                lightning.remove();
            }
        }
        var whirlwinds = ACTIVE_WHIRLWINDS.iterator();
        while (whirlwinds.hasNext()) {
            WhirlwindAction field = whirlwinds.next();
            UUID caster = field.getPowerUser().getUUID();
            if (field.level() == level && field.strikes(region)
                    && ZeroingContest.mayStop(requiem, caster, () -> ZeroingContest.reaches(requiem, field::strikes))) {
                field.center = null;
                affected.add(caster);
                whirlwinds.remove();
            }
        }
        return Set.copyOf(affected);
    }

    private static final class DarkAction extends EntityActionInstance {
        private final boolean tornado;
        private final Set<UUID> affected = new HashSet<>();
        private Vec3 position;
        private Vec3 velocity;
        private int burstTick = -1;
        private double fogRadius;
        private UUID casterId;
        private boolean fieldStopped;

        private DarkAction(EntityActionType ability, boolean tornado) {
            super(ability);
            this.tornado = tornado;
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel server) || !(getPerformer() instanceof StandEntity stand)
                    || !activeStand(user, stand)) {
                return;
            }
            LivingEntity aim = stand.aimsWithoutUser() ? stand : user;
            position = stand.position().add(0, 0.45, 0);
            velocity = Vec3.directionFromRotation(0, aim.getYHeadRot()).scale(DARK_SPEED);
            fogRadius = TwohCorpsePower.of(user).darkFogRadius();
            casterId = user.getUUID();
            if (!fieldStopped) {
                ACTIVE_DARK_FIELDS.add(this);
            }
            TwohVoice.trigger(user, TwohVoice.Trigger.DARK_ENERGY);
            tickField(server, stand, 0);
        }

        @Override
        public void actionTick() {
            if (position != null && getPhase() == ActionPhase.PERFORM && level() instanceof ServerLevel server
                    && getPhaseTick() >= 1 && getPerformer() instanceof StandEntity stand
                    && activeStand(getPowerUser(), stand)) {
                tickField(server, stand, (int) getPhaseTick());
            }
        }

        private boolean overlaps(AABB region) {
            double radius = radius();
            return position != null && region.distanceToSqr(position) <= radius * radius;
        }

        private double radius() {
            return tornado ? Math.max(fogRadius, DARK_TORNADO_RADIUS) : fogRadius;
        }

        /** Whether it is there already or on its way there. */
        private boolean comesTo(AABB box) {
            if (overlaps(box)) return true;
            double left = burstTick < 0 ? Math.max(0, DARK_TRAVEL_TICKS - getPhaseTick()) : 0;
            return box.inflate(radius()).clip(position, position.add(velocity.scale(left))).isPresent();
        }

        @Override
        public void actionPerformEnd() {
            if (casterId != null) {
                ACTIVE_DARK_FIELDS.remove(this);
            }
            super.actionPerformEnd();
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance next) {
            if (casterId != null) {
                ACTIVE_DARK_FIELDS.remove(this);
            }
            super.onActionCleared(next);
        }

        private void tickField(ServerLevel server, StandEntity stand, int tick) {
            if (tornado && burstTick >= 0 && tick >= burstTick) {
                if (!fieldStopped) {
                    burst(server, stand);
                }
                startRecovery();
                return;
            }
            if (fieldStopped) {
                return;
            }
            if (burstTick < 0) {
                Vec3 next = position.add(velocity);
                if (server.isPositionEntityTicking(BlockPos.containing(next))
                        && server.clip(new ClipContext(position, next, ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE, stand)).getType() == HitResult.Type.MISS) {
                    position = next;
                }
                else {
                    velocity = Vec3.ZERO;
                }
            }
            List<LivingEntity> targets = targetsAround(server, stand, position, fogRadius).stream()
                    .filter(target -> areaTarget(stand, target)).toList();
            for (LivingEntity target : targets) {
                if (fieldStopped) {
                    return;
                }
                TwohErosion.touchFog(getPowerUser(), target, stand);
            }
            if (fieldStopped) {
                return;
            }
            if (burstTick < 0) {
                if (tornado && (!targets.isEmpty() || tick == DARK_TRAVEL_TICKS - 1)) {
                    burstTick = tick + DARK_TORNADO_DELAY;
                    for (LivingEntity target : targets) {
                        target.addEffect(new MobEffectInstance(ModStatusEffects.STUN, DARK_TORNADO_STUN_TICKS), stand);
                    }
                }
                else if (!tornado) {
                    for (LivingEntity target : targets) {
                        if (affected.add(target.getUUID())) {
                            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DARK_PARALYSIS_TICKS, DARK_SLOWNESS_AMPLIFIER), stand);
                            target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, DARK_PARALYSIS_TICKS, DARK_FATIGUE_AMPLIFIER), stand);
                            target.addEffect(new MobEffectInstance(MobEffects.POISON, DARK_POISON_TICKS), stand);
                        }
                    }
                }
            }
            sendFx(server, new DarkFogFxOptions((float) fogRadius), position);
        }

        private void burst(ServerLevel server, StandEntity stand) {
            for (LivingEntity target : targetsAround(server, stand, position, fogRadius)) {
                if (fieldStopped) {
                    return;
                }
                if (!areaTarget(stand, target)) {
                    continue;
                }
                target.addEffect(new MobEffectInstance(MobEffects.POISON, DARK_POISON_TICKS), stand);
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, DARK_TORNADO_BLINDNESS_TICKS), stand);
                launch(target, position, DARK_TORNADO_KNOCKBACK, DARK_TORNADO_LAUNCH_PITCH, stand.getYRot());
            }
            if (!fieldStopped) {
                server.sendParticles(DARK_ENERGY_PARTICLE, position.x, position.y + 1, position.z,
                        52, 0.9, 1, 0.9, 0.18);
            }
        }
    }

    private static CastAbility whirlwindAbility(AbilityType<?> type, AbilityId id) {
        return new CastAbility(type, id, WhirlwindAction::new, "whirlwind_cast", StandPart.ARMS,
                WHIRLWIND_LEAD_TICKS, WHIRLWIND_LIVE_TICKS, 0, WHIRLWIND_COOLDOWN);
    }

    static final class WhirlwindAction extends EntityActionInstance {
        private final Set<UUID> hit = new HashSet<>();
        @Nullable private Vec3 center;
        private double lift;

        WhirlwindAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            super.onActionSet(previous);
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel server) || !(getPerformer() instanceof StandEntity stand)
                    || !activeStand(user, stand) || isRestoringInputLifecycle()
                    || server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                            .getHolder(WHIRLWIND_DAMAGE_TYPE).isEmpty()) {
                return;
            }
            LivingEntity aim = stand.aimsWithoutUser() ? stand : user;
            ActionTarget target = StandPrecisionRay.crosshair(aim, stand, WHIRLWIND_AIM_RANGE, false, true,
                    entity -> entity instanceof LivingEntity living && areaTarget(stand, living)
                            && !PerceptionBlockers.isBlocked(aim, living, PerceptionBlockers.Sight.AIM));
            center = target.getMainEntity() instanceof LivingEntity living
                    ? living.position() : aimedGround(server, aim, WHIRLWIND_AIM_RANGE);
            if (center != null && server.isPositionEntityTicking(BlockPos.containing(center))
                    && server.getWorldBorder().isWithinBounds(BlockPos.containing(center))) {
                lift = TwohCorpsePower.of(user).whirlwindLift();
                sendFx(server, new WhirlwindFxOptions(WHIRLWIND_RADIUS, WHIRLWIND_LEAD_TICKS,
                        WHIRLWIND_LIVE_TICKS), center);
                // Its place is chosen with the cast, so it is on its way there before it strikes.
                ACTIVE_WHIRLWINDS.add(this);
            } else {
                center = null;
            }
        }

        private boolean strikes(AABB box) {
            return center != null && box.distanceToSqr(center) <= WHIRLWIND_RADIUS * WHIRLWIND_RADIUS;
        }

        @Override
        public void actionPerformEnd() {
            ACTIVE_WHIRLWINDS.remove(this);
            super.actionPerformEnd();
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance next) {
            ACTIVE_WHIRLWINDS.remove(this);
            super.onActionCleared(next);
        }

        @Override
        public void actionTick() {
            if (getPhase() == ActionPhase.PERFORM && center != null && level() instanceof ServerLevel server
                    && getPerformer() instanceof StandEntity stand && activeStand(getPowerUser(), stand)) {
                applyWhirlwind(server, stand, center, lift, hit);
            }
        }
    }

    static void applyWhirlwind(ServerLevel level, StandEntity stand, Vec3 center, double lift, Set<UUID> hit) {
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(WHIRLWIND_DAMAGE_TYPE);
        if (type.isEmpty()) {
            return;
        }
        LivingEntity user = stand.getUser();
        DamageSource damage = new DamageSource(type.get(), user);
        for (LivingEntity target : targetsAround(level, stand, center, WHIRLWIND_RADIUS)) {
            if (areaTarget(stand, target) && hit.add(target.getUUID())
                    && TwohTrueDamage.skillHit(target, damage, WHIRLWIND_DAMAGE)) {
                Vec3 movement = target.getDeltaMovement();
                target.setDeltaMovement(movement.x, lift, movement.z);
                target.hasImpulse = true;
                target.hurtMarked = true;
            }
        }
    }

    public static final class LightningAbility extends CastAbility {
        public LightningAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, LightningAction::new, "lightning_pose", StandPart.MAIN_BODY,
                    LIGHTNING_WINDUP, LightningAction.PERFORM_TICKS, LIGHTNING_RECOVERY, LIGHTNING_COOLDOWN);
        }

        @Override
        public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
            return false;
        }
    }

    private static final class LightningAction extends EntityActionInstance {
        private static final int PERFORM_TICKS = 10;
        private static final AtomicInteger NEXT_CAST_ID = new AtomicInteger();
        private static final double GOLDEN_ANGLE = Math.PI * (3.0 - Math.sqrt(5.0));
        private static final double SKY_RING_MARGIN = 4.0;

        private final Map<UUID, Integer> hits = new HashMap<>();
        @Nullable private ClusterCast cast;
        private TwohCorpsePower strength;
        private int maxHits;
        private int nextBolt;
        private boolean armed;

        private LightningAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel server) || !(getPerformer() instanceof StandEntity stand)
                    || !activeStand(user, stand)) {
                return;
            }
            LivingEntity looker = ActionTargetRange.standLooker(stand, user);
            ActionTarget target = lookTarget(looker, stand, LIGHTNING_AIM_RANGE,
                    PerceptionBlockers.Sight.INSTANT_TIME_STOP);
            Vec3 impact = lightningCenter(server, looker, target);
            if (impact == null || !lightningImpactAvailable(server, impact)) {
                startRecovery();
                return;
            }

            strength = TwohCorpsePower.of(user);
            var started = new ClusterCast(NEXT_CAST_ID.getAndUpdate(id -> id == Integer.MAX_VALUE ? 0 : id + 1),
                    strength.lightningBolts(), impact, strength.scaled(3.0, 0.25));
            cast = started;
            ACTIVE_LIGHTNING_FIELDS.add(this);
            maxHits = TwohArmament.lightningMaxHitsPerTarget();
            armed = TwohArmament.active(user);

            blink(server, stand, user, target);
            TwohVoice.trigger(user, TwohVoice.Trigger.LIGHTNING);
            if (ability instanceof LightningAbility lightning) {
                lightning.setCooldownOnUse(StandPower.get(user));
            }
            strikeStep(server, stand, user, started, 0);
        }

        private static void blink(ServerLevel server, StandEntity stand, LivingEntity user, ActionTarget target) {
            Vec3 landing = BlinkLanding.landingPos(server, user, target, LIGHTNING_AIM_RANGE, false);
            AABB box = user.getBoundingBox().move(landing.subtract(user.position()));
            if (landing.distanceToSqr(user.position()) > Mth.square(LIGHTNING_AIM_RANGE)
                    || !server.isPositionEntityTicking(BlockPos.containing(landing))
                    || !server.getWorldBorder().isWithinBounds(box) || !server.noCollision(user, box)
                    || BlinkLanding.refusesLanding(server, user, landing)) {
                return;
            }

            TimeStopBlinkAbility.teleportFacing(user, landing, TimeStopBlinkAbility.getFacingYaw(target, landing));
            StandUtil.playStandEntitySound(stand, ModSoundEvents.THE_WORLD_TIME_STOP_BLINK, 1, 1);
        }

        @Override
        public void actionTick() {
            LivingEntity user = getPowerUser();
            if (cast != null && getPhase() == ActionPhase.PERFORM && level() instanceof ServerLevel server
                    && getPerformer() instanceof StandEntity stand && activeStand(user, stand)) {
                strikeStep(server, stand, user, cast, (int) getPhaseTick());
            }
        }

        private boolean strikes(ServerLevel level, AABB region) {
            if (cast == null || level() != level || getPhase() != ActionPhase.PERFORM) {
                return false;
            }
            double reach = cast.radius() + LIGHTNING_HIT_RADIUS;
            return region.distanceToSqr(cast.centre()) <= reach * reach;
        }

        @Override
        public void actionPerformEnd() {
            ACTIVE_LIGHTNING_FIELDS.remove(this);
            super.actionPerformEnd();
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance next) {
            ACTIVE_LIGHTNING_FIELDS.remove(this);
            super.onActionCleared(next);
        }

        private void strikeStep(ServerLevel server, StandEntity stand, LivingEntity user, ClusterCast cast, int tick) {
            int count = cast.count();
            double radius = cast.radius();
            while (this.cast == cast && nextBolt < count && scheduledTick(nextBolt, count) == tick) {
                int index = nextBolt++;
                double fraction = (double) index / (count - 1);
                double distance = radius * fraction * fraction;
                double angle = GOLDEN_ANGLE * index;
                double x = Math.cos(angle);
                double z = Math.sin(angle);
                Vec3 impact = cast.centre().add(x * distance, 0, z * distance);
                double skyOffset = radius + SKY_RING_MARGIN - distance;
                strike(server, stand, user, impact, (float) (x * skyOffset), (float) (z * skyOffset), cast, index);
            }
            if (nextBolt == count) {
                ACTIVE_LIGHTNING_FIELDS.remove(this);
            }
        }

        private static int scheduledTick(int index, int count) {
            return (int) Math.round((PERFORM_TICKS - 1) * (double) index / (count - 1));
        }

        private void strike(ServerLevel server, StandEntity stand, LivingEntity user, Vec3 impact,
                float skyOffsetX, float skyOffsetZ, ClusterCast cast, int index) {
            if (!lightningImpactAvailable(server, impact)) {
                return;
            }
            var bolt = TwohLightningBolt.create(server, impact, strength.fullPower(), skyOffsetX, skyOffsetZ, cast, index);
            if (!server.addFreshEntity(bolt)) {
                return;
            }
            DamageSource source = armed ? TwohArmament.trueSource(server, bolt, user)
                    : new DamageSource(DamageUtil.type(server, LIGHTNING_DAMAGE_TYPE), bolt, user);
            for (LivingEntity target : targetsAround(server, stand, impact, LIGHTNING_HIT_RADIUS)) {
                if (this.cast != cast) {
                    return;
                }
                UUID id = target.getUUID();
                int landed = hits.getOrDefault(id, 0);
                if (landed >= maxHits || (armed && !TwohTrueDamage.mayHitWithBolt(user, target))) {
                    continue;
                }
                if (bolt.hurtAndCheckDamage(target, source, strength.lightningDamage())) {
                    hits.put(id, landed + 1);
                }
            }
        }
    }

    @Nullable
    private static Vec3 lightningCenter(ServerLevel server, LivingEntity looker, ActionTarget target) {
        if (target.getMainEntity() instanceof LivingEntity living) {
            return living.position();
        }
        if (target.getType() != ActionTarget.TargetType.BLOCK) {
            return null;
        }
        Vec3 eyes = looker.getEyePosition();
        BlockHitResult hit = HitResultUtil.clipBlocks(new ClipContext(eyes,
                eyes.add(looker.getLookAngle().normalize().scale(LIGHTNING_AIM_RANGE)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, looker), server);
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
    }

    private static boolean lightningImpactAvailable(ServerLevel server, Vec3 impact) {
        BlockPos pos = BlockPos.containing(impact);
        return server.isPositionEntityTicking(pos) && server.getWorldBorder().isWithinBounds(pos);
    }

    private static void onLightningDamage(LivingDamageEvent.Post event) {
        var source = event.getSource();
        if (source.getDirectEntity() instanceof TwohLightningBolt bolt && TwohTrueDamage.landed(event)) {
            bolt.noteDamage(source, event.getEntity());
        }
    }

    static void armamentBolt(ServerLevel server, LivingEntity owner, LivingEntity struck) {
        Vec3 impact = struck.position();
        TwohCorpsePower strength = TwohCorpsePower.of(owner);
        if (!lightningImpactAvailable(server, impact)) {
            return;
        }
        var bolt = TwohLightningBolt.create(server, impact, strength.fullPower());
        if (!server.addFreshEntity(bolt)) {
            return;
        }
        DamageSource source = TwohArmament.trueSource(server, bolt, owner);
        AABB area = new AABB(impact, impact).inflate(LIGHTNING_HIT_RADIUS);
        double radiusSqr = Mth.square(LIGHTNING_HIT_RADIUS);
        for (LivingEntity target : server.getEntitiesOfClass(LivingEntity.class, area,
                target -> target.getBoundingBox().distanceToSqr(impact) <= radiusSqr
                        && TwohTrueDamage.mayHitWithBolt(owner, target))) {
            TwohTrueDamage.skillHit(target, source, strength.lightningDamage());
        }
    }
}
