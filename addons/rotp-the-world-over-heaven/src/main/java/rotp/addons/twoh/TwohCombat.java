package rotp.addons.twoh;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import org.joml.Intersectiond;
import org.joml.Vector3d;

import rotp.addons.twoh.fx.WindPressureFxOptions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.core.api.world.StandingPlaces;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility.StandEntityChargedHeavy;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohCombat {
    static final ResourceKey<DamageType> WIND_PRESSURE = ResourceKey.create(
            Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("wind_pressure"));
    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, TheWorldOverHeavenAddon.MOD_ID);
    static final DeferredHolder<MobEffect, MobEffect> HAZE = EFFECTS.register("haze", HazeEffect::new);
    private static final AttributeModifier HAZE_FOLLOW_RANGE = new AttributeModifier(
            TheWorldOverHeavenAddon.id("haze"), -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final EntityCustomEffectType<FistFrame> FIST_FRAME =
            new EntityCustomEffectType<>(TheWorldOverHeavenAddon.id("melee_hit_frame"), FistFrame::new);
    private static final float WIND_DAMAGE_FRACTION = 0.4F;
    private static final float WIND_KNOCKBACK = 0.6F;
    private static final int WIND_TARGET_LIMIT = 8;
    private static final double WIND_HALF_WIDTH = 0.75;
    private static final double FIST_EYE_DROP = 0.3;
    private static final double FIST_FORWARD = 0.65;
    private static final int LIGHT_POISON_TICKS = 40;
    private static final int LIGHT_POISON_AMPLIFIER = 0;
    private static final int HEAVY_POISON_AMPLIFIER = 1;
    private static final Vector3d WORLD_X = new Vector3d(1, 0, 0);
    private static final Vector3d WORLD_Y = new Vector3d(0, 1, 0);
    private static final Vector3d WORLD_Z = new Vector3d(0, 0, 1);
    private static final Map<ServerPlayer, State> USERS = new WeakHashMap<>();
    private static MeleeSettings meleeSettings = new MeleeSettings(() -> true, () -> true);

    private record Ground(ResourceKey<Level> dimension, Vec3 position) {
        boolean supported(ServerPlayer player) {
            return dimension == player.level().dimension() && StandingPlaces.canStand(player.level(), player,
                    player.getDimensions(player.getPose()), position, position.y);
        }
    }

    record MeleeSettings(BooleanSupplier windPressure, BooleanSupplier meleePoison) {}

    private static final class State {
        @Nullable Ground safeGround;
        @Nullable Ground previousGround;
        long nextRescue;
    }

    private TwohCombat() {}

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        TwohArmament.register(modBus);
    }

    public static void configure(BooleanSupplier windPressure, BooleanSupplier meleePoison) {
        meleeSettings = new MeleeSettings(windPressure, meleePoison);
    }

    static MeleeSettings meleeSettings() {
        return meleeSettings;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void observeHeavyAction(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof StandEntity stand) || !(stand.level() instanceof ServerLevel)
                || !TwohConfig.enabled() || !TwohAttacks.activeStand(stand.getUser(), stand)) {
            return;
        }
        EntityActionInstance action = stand.getCurStandAction();
        if (action != null && isHeavyFist(action) && fistFrame(action) == null) {
            action.getPunchModifiers().add(FIST_FRAME.create(stand.level()));
        }
    }

    @SubscribeEvent
    public static void landedFist(LivingDamageEvent.Post event) {
        var source = event.getSource();
        if (!(event.getEntity().level() instanceof ServerLevel) || !TwohConfig.enabled()
                || !TwohTrueDamage.originatesAs(source, ModDamageTypes.STAND_ATTACK)
                || !(source.getDirectEntity() instanceof StandEntity stand)
                || !TwohAttacks.activeStand(stand.getUser(), stand)
                || !TwohTrueDamage.landed(event)) {
            return;
        }
        var action = EntityActionInstance._runningOwnTick();
        if (action == null || action.getPerformer() != stand || action.getPhase() != ActionPhase.PERFORM
                || !(action.ability instanceof Ability ability)) {
            return;
        }
        if (stand.getUser() instanceof ServerPlayer user && action instanceof StandEntityBarrage
                && (ability.name().equals("barrage") || ability.name().equals("rush_attack"))) {
            int hits = source instanceof DamageSourceModified modified
                    ? Math.max(1, modified.jojo_ripples$barrageHitsCount()) : 1;
            TwohArmament.landedBarrage(user, stand, action, event.getEntity(), hits);
        }
        if (isHeavyFist(action)) {
            FistFrame frame = fistFrame(action);
            if (frame != null && meleeSettings.meleePoison().getAsBoolean()) {
                frame.landed.add(event.getEntity());
            }
        } else if (meleeSettings.meleePoison().getAsBoolean()) {
            switch (ability.name()) {
                case "punch", "grab_punch" -> {
                    if (action instanceof StandEntityPunch) {
                        applyFistEffects(stand, event.getEntity(), false);
                    }
                }
                case "barrage", "grab_barrage" -> {
                    if (action instanceof StandEntityBarrage) {
                        applyFistEffects(stand, event.getEntity(), false);
                    }
                }
                case "rush_attack" -> {
                    if (ability instanceof TwohAttacks.RushAbility) {
                        applyFistEffects(stand, event.getEntity(), (int) action.getPhaseTick() == TwohTuning.RUSH_PERFORM_TICKS - 1);
                    }
                }
                default -> {}
            }
        }
    }

    private static boolean isHeavyFist(EntityActionInstance action) {
        if (!(action.ability instanceof Ability ability)) {
            return false;
        }
        return switch (ability.name()) {
            case "heavy_punch", "grab_heavy_punch" -> action instanceof StandEntityHeavyPunch;
            case "heavy_charged" -> action instanceof StandEntityChargedHeavy;
            case "takedown" -> ability instanceof TwohAttacks.TakedownAbility;
            default -> false;
        };
    }

    @Nullable
    private static FistFrame fistFrame(EntityActionInstance action) {
        for (StandEffectInstance modifier : action.getPunchModifiers()) {
            if (modifier instanceof FistFrame frame) {
                return frame;
            }
        }
        return null;
    }

    private static final class FistFrame extends StandEffectInstance {
        private final Set<LivingEntity> landed = new HashSet<>();
        private boolean struck;

        private FistFrame(EntityCustomEffectType<?> type) {
            super(type);
        }

        @Override protected void start() {}
        @Override protected void tick() {}
        @Override protected void stop() { landed.clear(); }

        @Override
        public void onModifiedActionTick(EntityActionInstance action) {
            if (struck || action.getPhase() != ActionPhase.PERFORM
                    || !(action.getPerformer() instanceof StandEntity stand)
                    || !(stand.level() instanceof ServerLevel level)
                    || !TwohAttacks.activeStand(stand.getUser(), stand)) {
                return;
            }
            boolean charged = action instanceof StandEntityChargedHeavy;
            boolean atHitFrame = charged ? action.getPhaseTick() + 1 >= action.getCurPhaseLength()
                    : action.getPhaseTick() < 1;
            if (!atHitFrame) {
                return;
            }
            struck = true;
            // The charged block blast shares the fist's damage type. Only the resolved entity contact was a fist hit.
            LivingEntity contact = action.punchedTarget != null
                    && action.punchedTarget.getMainEntity() instanceof LivingEntity living ? living : null;
            if (contact != null && landed.contains(contact)) {
                applyFistEffects(stand, contact, true);
            }
            landed.clear();

            if (meleeSettings.windPressure().getAsBoolean()) {
                float damage = charged ? StandStatFormulas.getChargedHeavyAttackDamage(
                        stand.getAttackDamage(), stand.getAttackSpeed(), stand.getPrecision())
                        : StandStatFormulas.getHeavyAttackDamage(stand.getAttackDamage());
                emitWind(level, stand, contact, damage);
            }
        }
    }

    static Vec3 windOrigin(StandEntity stand) {
        // The server has the Stand's rotation and scale. Model bones are evaluated on the client.
        float scale = stand.getScale();
        return stand.getEyePosition().subtract(0, FIST_EYE_DROP * scale, 0)
                .add(stand.getLookAngle().scale(FIST_FORWARD * scale));
    }

    static void emitWind(ServerLevel level, StandEntity stand, @Nullable LivingEntity contact, float damage) {
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(WIND_PRESSURE);
        if (type.isEmpty()) {
            return;
        }
        Vec3 fist = windOrigin(stand);
        Vec3 look = stand.getLookAngle();
        double reach = TwohCorpsePower.of(stand.getUser()).windPressureReach();
        Vec3 right = Vec3.directionFromRotation(0, stand.getYRot() - 90);
        Vec3 up = look.cross(right);
        var center = vector(fist.add(look.scale(reach / 2)));
        var halfSize = new Vector3d(WIND_HALF_WIDTH, WIND_HALF_WIDTH, reach / 2);
        var rightAxis = vector(right);
        var upAxis = vector(up);
        var forwardAxis = vector(look);
        var bounds = new AABB(fist, fist.add(look.scale(reach))).inflate(Math.sqrt(2) * WIND_HALF_WIDTH);
        var source = new DamageSource(type.get(), stand, stand.getUser());
        ((DamageSourceModified) source).jojo_ripples$modifyKnockback(0, 0);
        TwohAttacks.sendFx(level, new WindPressureFxOptions(
                (float) look.x, (float) look.y, (float) look.z, (float) reach), fist);
        level.getEntitiesOfClass(LivingEntity.class, bounds, target -> target != contact
                        && TwohAttacks.canAffect(stand, target)
                        && intersectsWind(target.getBoundingBox(), center, rightAxis, upAxis, forwardAxis, halfSize))
                .stream().sorted(Comparator.comparingDouble((LivingEntity target) -> target.getBoundingBox().distanceToSqr(fist))
                        .thenComparingInt(LivingEntity::getId))
                .limit(WIND_TARGET_LIMIT).forEach(target -> {
                    if (TwohTrueDamage.skillHit(target, source, damage * WIND_DAMAGE_FRACTION)) {
                        DamageUtil.knockback3d(target, WIND_KNOCKBACK, stand.getXRot(), stand.getYRot());
                    }
                });
    }

    private static boolean intersectsWind(AABB box, Vector3d center, Vector3d right, Vector3d up,
            Vector3d forward, Vector3d halfSize) {
        var targetHalfSize = new Vector3d(box.getXsize() / 2, box.getYsize() / 2, box.getZsize() / 2);
        return Intersectiond.testObOb(center, right, up, forward, halfSize,
                vector(box.getCenter()), WORLD_X, WORLD_Y, WORLD_Z, targetHalfSize);
    }

    private static Vector3d vector(Vec3 value) {
        return new Vector3d(value.x, value.y, value.z);
    }

    private static void applyFistEffects(StandEntity stand, LivingEntity target, boolean heavy) {
        applyFistEffects(stand, target, heavy, TwohCorpsePower.of(stand.getUser()));
    }

    static void applyFistEffects(StandEntity stand, LivingEntity target, boolean heavy, TwohCorpsePower corpse) {
        if (!target.isAlive()) {
            return;
        }
        int duration = heavy ? corpse.heavyPoisonTicks() : LIGHT_POISON_TICKS;
        int amplifier = heavy ? HEAVY_POISON_AMPLIFIER : LIGHT_POISON_AMPLIFIER;
        var poison = target.getEffect(MobEffects.POISON);
        if (poison == null || (!poison.isInfiniteDuration() && poison.getDuration() <= duration)) {
            target.addEffect(new MobEffectInstance(MobEffects.POISON, duration, amplifier), stand);
        }
        var writer = stand.getUser();
        if (corpse.fullPower() && writer != null
                && target.addEffect(new MobEffectInstance(HAZE, corpse.hazeTicks(), 0, false, false, true), stand)) {
            rotp.addons.twoh.overwrite.CorpseMiracles.recordWithering(writer, target, HAZE.getId());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hazeExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance().getEffect().is(HAZE.getId())) {
            removeHazeModifier(event.getEntity());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hazeRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect().is(HAZE.getId())) {
            removeHazeModifier(event.getEntity());
        }
    }

    private static void removeHazeModifier(LivingEntity entity) {
        if (entity instanceof Mob && !entity.level().isClientSide()) {
            var followRange = entity.getAttribute(Attributes.FOLLOW_RANGE);
            if (followRange != null) {
                followRange.removeModifier(HAZE_FOLLOW_RANGE.id());
            }
        }
    }

    private static final class HazeEffect extends MobEffect {
        private HazeEffect() {
            super(MobEffectCategory.HARMFUL, 0x77717F);
        }

        @Override
        public void onEffectAdded(LivingEntity entity, int amplifier) {
            if (entity instanceof Mob mob && !entity.level().isClientSide()) {
                installHazeModifier(mob);
                mob.setTarget(null);
            }
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return true;
        }

        @Override
        public boolean applyEffectTick(LivingEntity entity, int amplifier) {
            if (entity instanceof Mob mob && !entity.level().isClientSide()) {
                // A transient modifier must be restored when an entity loads a saved effect.
                installHazeModifier(mob);
            }
            return true;
        }

        private static void installHazeModifier(Mob mob) {
            var followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
            if (followRange != null && !followRange.hasModifier(HAZE_FOLLOW_RANGE.id())) {
                followRange.addTransientModifier(HAZE_FOLLOW_RANGE);
            }
        }
    }

    public static boolean hasMark(ServerPlayer player, LivingEntity target) {
        return OverwriteMarks.hasMark(player, target);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!TheWorldOverHeavenAddon.isTwoh(player)) {
            USERS.remove(player);
            return;
        }
        State state = USERS.computeIfAbsent(player, ignored -> new State());
        if (player.tickCount % TwohTuning.SAFE_GROUND_INTERVAL == 0 && player.onGround() && !player.isOnFire()
                && !player.isInWater() && player.level().getBlockState(player.blockPosition().below())
                        .isFaceSturdy(player.level(), player.blockPosition().below(), Direction.UP)) {
            // Standing on the same block for another second must not displace the last way back.
            if (state.safeGround != null && !BlockPos.containing(state.safeGround.position).equals(player.blockPosition())
                    && state.safeGround.supported(player)) {
                state.previousGround = state.safeGround;
            }
            state.safeGround = new Ground(player.level().dimension(), player.position());
        }
    }

    public static void forget(ServerPlayer player) {
        USERS.remove(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void rescue(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !TheWorldOverHeavenAddon.isTwoh(player)
                || !TwohConfig.enabled() || !TwohConfig.FALL_RESCUE.get()) {
            return;
        }
        boolean voidDamage = event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD);
        boolean lethalFall = event.getSource().is(DamageTypes.FALL)
                && event.getNewDamage() >= player.getHealth() + player.getAbsorptionAmount();
        if ((!voidDamage && !lethalFall) || !tryRescue(player)) {
            return;
        }
        event.setNewDamage(0);
    }

    static boolean tryRescue(ServerPlayer player) {
        State state = USERS.get(player);
        long now = player.level().getGameTime();
        if (state == null || state.safeGround == null || state.safeGround.dimension != player.level().dimension()
                || now < state.nextRescue) {
            return false;
        }
        Ground ground = state.safeGround;
        if (!ground.supported(player)) {
            ground = state.previousGround;
            if (ground == null || !ground.supported(player)) return false;
        }
        Vec3 pos = ground.position;
        state.nextRescue = now + TwohTuning.FALL_RESCUE_COOLDOWN;
        player.teleportTo(pos.x, pos.y, pos.z);
        player.resetFallDistance();
        TheWorldOverHeavenAddon.play(player, "time_stop");
        TwohVoice.trigger(player, TwohVoice.Trigger.BLINK);
        return true;
    }

}
