package rotp.addons.tusk.effect;

import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.network.TuskSpinVisualPayload;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Infinite Rotation. A Stand and its user share one rotation (0.8.1): the record and its pulses live on the user, the
 * summoned Stand carries a mirror of the effect and its Slowness, and clearing either clears both.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class InfiniteSpinEffect extends MobEffect {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, TuskAddon.id("infinite_spin"));

    private static final ResourceKey<MobEffect> LOVE_TRAIN = ResourceKey.create(Registries.MOB_EFFECT,
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "love_train"));
    private static final ResourceLocation MANDOM_REWIND =
            ResourceLocation.fromNamespaceAndPath("rotp_mandom", "time_rewind");
    private static final int PULSE_INTERVAL = 10;
    private static final int MAX_STEP = 256;
    private static final int SLOW_AMPLIFIER = 9;
    private static final int SLOW_DURATION = 20;
    private static final double NAIL_SLACK = 2.0;
    private static final double NAIL_PULL = 0.4;
    private static final double NAIL_SPEED_LIMIT = 1.5;
    private static final String OWN_SLOW = "OwnSlow";
    private static final String MIRROR = "rotp_t:infinite_spin_mirror";
    private static final Map<LivingEntity, LivingDeathEvent> PENDING_DEATHS = new IdentityHashMap<>();

    public InfiniteSpinEffect() {
        super(MobEffectCategory.HARMFUL, 16765757);
    }

    public static double damage(int step, double cap) {
        return Math.min(cap, Math.pow(2.0, 1.0 + 0.4 * Math.clamp(step, 0, MAX_STEP)));
    }

    public static boolean active(LivingEntity target) {
        return target.level().isClientSide() ? target.hasEffect(TuskAddon.INFINITE_SPIN)
                : InfiniteSpinState.find(body(target)) != null || InfiniteSpinState.find(target) != null;
    }

    public static boolean isGolden(LivingEntity target) {
        CompoundTag data = InfiniteSpinState.find(body(target));
        return data != null && data.getBoolean(InfiniteSpinState.GOLDEN);
    }

    public static boolean appliedBy(LivingEntity target, UUID owner) {
        return owner.equals(owner(target));
    }

    /** Who put the rotation on this body; null when nobody is kept. */
    @Nullable
    public static UUID owner(LivingEntity target) {
        CompoundTag data = InfiniteSpinState.find(body(target));
        return data != null && data.hasUUID(InfiniteSpinState.OWNER) ? data.getUUID(InfiniteSpinState.OWNER) : null;
    }

    public static void clearExternal(LivingEntity target, Predicate<UUID> protectedOwner) {
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = InfiniteSpinState.find(target);
        if (body(target) != target) {
            // Selecting a manifestation must not clear rotation on its unselected user.
            if (isExternal(data, protectedOwner)) {
                clearSingle(level, target);
            }
            return;
        }
        StandEntity stand = manifestation(target);
        if (data == null && stand != null) {
            // Before the rotation was stored on its user, the manifestation kept its own record.
            data = InfiniteSpinState.find(stand);
        }
        if (isExternal(data, protectedOwner)) {
            clear(target);
        }
    }

    private static boolean isExternal(@Nullable CompoundTag data, Predicate<UUID> protectedOwner) {
        return data != null && data.hasUUID(InfiniteSpinState.OWNER)
                && !protectedOwner.test(data.getUUID(InfiniteSpinState.OWNER));
    }

    public static int step(LivingEntity target) {
        CompoundTag data = InfiniteSpinState.find(body(target));
        return data == null ? -1 : data.getInt(InfiniteSpinState.STEP);
    }

    public static boolean hasSavedState(MinecraftServer server, UUID target) {
        return InfiniteSpinState.contains(server, target);
    }

    /** Whether this entity carries its user's rotation as a Stand mirror. */
    public static boolean mirrors(LivingEntity target) {
        return target.getPersistentData().contains(MIRROR, Tag.TAG_COMPOUND);
    }

    public static long startedAt(LivingEntity target) {
        target = body(target);
        long now = target.level().getGameTime();
        CompoundTag data = InfiniteSpinState.find(target);
        if (data == null) {
            return now;
        }
        if (!data.contains(InfiniteSpinState.STARTED_AT)) {
            data.putLong(InfiniteSpinState.STARTED_AT,
                    now - (long) Math.max(0, data.getInt(InfiniteSpinState.STEP)) * PULSE_INTERVAL);
            InfiniteSpinState.dirty((ServerLevel) target.level(), target);
        }
        return data.getLong(InfiniteSpinState.STARTED_AT);
    }

    public static void apply(LivingEntity target, @Nullable LivingEntity owner) {
        apply(target, owner, owner != null && TuskGoldenSpin.active(owner));
    }

    public static void apply(LivingEntity target, @Nullable LivingEntity owner, boolean golden) {
        apply(target, owner, golden, 0, false);
    }

    /** The nail or its hole carries the launch-time Perfect Golden Spin even after the gauge is spent. */
    public static void applyNail(LivingEntity target, @Nullable LivingEntity owner, boolean carrierGolden) {
        apply(target, owner, carrierGolden, 0, true);
    }

    public static void applyAtMaximum(LivingEntity target, LivingEntity owner) {
        apply(target, owner, true, MAX_STEP, false);
    }

    private static void apply(LivingEntity target, @Nullable LivingEntity owner, boolean golden, int step,
                              boolean nail) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive()) {
            return;
        }
        LivingEntity user = body(target);
        if (!user.isAlive() || user.level() != target.level() || InfiniteSpinRules.sheltered(user)) {
            return;
        }
        StandEntity stand = manifestation(user);
        migrate(level, target, user);
        migrate(level, stand, user);

        CompoundTag data = InfiniteSpinState.find(user);
        if (hasLoveTrain(user)) {
            if (data != null && !data.getBoolean(InfiniteSpinState.GOLDEN)) {
                clear(target);
                data = null;
            }
            if (!golden) {
                return;
            }
        }
        if (data != null) {
            clear(target);
            return;
        }
        MobEffectInstance effect = installEffect(user, golden);
        if (effect != null) {
            CompoundTag state = InfiniteSpinState.start(level, user, owner, golden, step);
            if (nail && golden) {
                InfiniteSpinState.anchorNail(state, level, user.position());
            }
            syncSpin(level, user, effect);
            if (!InfiniteSpinRules.paused(user)) {
                refreshSlow(level, user, state);
            }
            mirror(level, user, stand, golden);
            if (target != stand) {
                mirror(level, user, target, golden);
            }
        }
    }

    private static LivingEntity body(LivingEntity target) {
        return target instanceof StandEntity stand && stand.getUser() != null && stand.getUser() != target
                ? stand.getUser() : target;
    }

    @Nullable
    private static StandEntity manifestation(LivingEntity user) {
        StandPower power = user instanceof StandEntity ? null : StandPower.get(user);
        return power != null && power.getSummonedStandEntity() instanceof StandEntity stand && stand.getUser() == user
                ? stand : null;
    }

    // A record a Stand kept under its own UUID belongs to its user.
    private static void migrate(ServerLevel level, @Nullable LivingEntity stand, LivingEntity user) {
        if (stand == null || stand == user) {
            return;
        }
        CompoundTag old = InfiniteSpinState.find(stand);
        if (old == null) {
            return;
        }
        if (InfiniteSpinState.find(user) == null) {
            InfiniteSpinState.adopt(level, user, old);
        }
        InfiniteSpinState.clear(level, stand);
        mirrorData(stand).putBoolean(InfiniteSpinState.GOLDEN, old.getBoolean(InfiniteSpinState.GOLDEN));
    }

    private static CompoundTag mirrorData(LivingEntity stand) {
        CompoundTag persistent = stand.getPersistentData();
        if (!persistent.contains(MIRROR, Tag.TAG_COMPOUND)) {
            persistent.put(MIRROR, new CompoundTag());
        }
        return persistent.getCompound(MIRROR);
    }

    private static void mirror(ServerLevel level, LivingEntity user, @Nullable LivingEntity stand, boolean golden) {
        if (stand == null || stand == user || stand.isRemoved() || !stand.isAlive() || stand.level() != user.level()) {
            return;
        }
        migrate(level, stand, user);
        CompoundTag data = mirrorData(stand);
        data.putBoolean(InfiniteSpinState.GOLDEN, golden);
        if (restoreEffect(level, stand, golden) != null) {
            if (InfiniteSpinRules.paused(user)) {
                releaseSlow(level, stand, data);
            } else {
                refreshSlow(level, stand, data);
            }
        }
    }

    @Nullable
    private static MobEffectInstance installEffect(LivingEntity target, boolean golden) {
        MobEffectInstance effect = new MobEffectInstance(TuskAddon.INFINITE_SPIN, -1, 0, false, true, true);
        Method permit = SpinIntegration.APPLY;
        if (permit == null) {
            target.forceAddEffect(effect, null);
            return target.getEffect(TuskAddon.INFINITE_SPIN) == effect ? effect : null;
        }
        try {
            return Boolean.TRUE.equals(permit.invoke(null, target, effect, golden)) ? effect : null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not apply Infinite Rotation through Spin", e);
        }
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity target, int amplifier) {
        if (target.level() instanceof ServerLevel level && target.isAlive() && target.tickCount % PULSE_INTERVAL == 0
                && body(target) == target) {
            CompoundTag data = InfiniteSpinState.find(target);
            if (data != null && (data.getBoolean(InfiniteSpinState.GOLDEN) || !hasLoveTrain(target))
                    && !InfiniteSpinRules.paused(target)) {
                pulse(level, target, data);
            }
        }
        return true;
    }

    private static void pulse(ServerLevel level, LivingEntity target, CompoundTag data) {
        long time = level.getGameTime();
        if (data.contains("PulseTick") && data.getInt("PulseTick") == target.tickCount && data.getLong("PulseTime") == time) {
            return;
        }
        data.putInt("PulseTick", target.tickCount);
        data.putLong("PulseTime", time);
        int step = Math.clamp(data.getInt(InfiniteSpinState.STEP), 0, MAX_STEP);
        double cap = TuskConfig.infiniteSpinDamageCap();
        double amount = damage(step, cap);
        if (amount > 0.0) {
            Entity owner = data.hasUUID(InfiniteSpinState.OWNER)
                    ? level.getEntity(data.getUUID(InfiniteSpinState.OWNER)) : null;
            DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(DAMAGE), owner);
            if (target instanceof EnderDragon dragon) {
                dragon.hurt(dragon.head, source, (float) amount);
            } else {
                TuskMultipartTargets.firstBodyPart(target).hurt(source, (float) amount);
            }
        }
        if (amount < cap) {
            data.putInt(InfiniteSpinState.STEP, Math.min(MAX_STEP, step + 1));
        }
        InfiniteSpinState.dirty(level, target);
        level.playSound(null, target.blockPosition(), TuskAddon.INFINITE_SPIN_TICK.get(), target.getSoundSource(), 0.3F, 1.0F);
    }

    private static void refreshSlow(ServerLevel level, LivingEntity target, CompoundTag data) {
        MobEffectInstance current = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (current != null && (current.getAmplifier() > SLOW_AMPLIFIER
                || current.getAmplifier() == SLOW_AMPLIFIER
                        && (current.isInfiniteDuration() || current.getDuration() >= PULSE_INTERVAL))) {
            return;
        }
        MobEffectInstance slow = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_DURATION,
                SLOW_AMPLIFIER, false, false, true);
        Method permit = SpinIntegration.APPLY_SECONDARY;
        boolean applied;
        if (data.getBoolean(InfiniteSpinState.GOLDEN) && permit != null) {
            try {
                applied = Boolean.TRUE.equals(permit.invoke(null, target, slow));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not apply Infinite Rotation Slowness through Spin", e);
            }
        } else {
            applied = target.addEffect(slow);
        }
        if (applied) {
            if (!data.getBoolean(OWN_SLOW)) {
                data.putBoolean(OWN_SLOW, true);
                InfiniteSpinState.dirty(level, target);
            }
            syncEffect(level, target, target.getEffect(MobEffects.MOVEMENT_SLOWDOWN));
        }
    }

    private static void releaseSlow(ServerLevel level, LivingEntity target, CompoundTag data) {
        if (data.getBoolean(OWN_SLOW)) {
            clearSlow(level, target);
            data.remove(OWN_SLOW);
            InfiniteSpinState.dirty(level, target);
        }
    }

    /** The same person goes on in another body, which takes the record over; the effect and the clients follow with its tick. */
    public static void move(LivingEntity from, LivingEntity to) {
        if (!(from.level() instanceof ServerLevel) || !(to.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = InfiniteSpinState.find(body(from));
        if (data == null || body(from) == body(to)) {
            return;
        }
        // Clearing also ends what somebody has written into the record for the old body, so it comes before the copy.
        clear(from);
        CompoundTag moved = data.copy();
        moved.remove(OWN_SLOW);
        InfiniteSpinState.adopt(level, body(to), moved);
    }

    /** Clears the rotation of the target's body, of the body's summoned Stand and of the target itself. */
    public static boolean clear(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) {
            return false;
        }
        LivingEntity user = body(target);
        StandEntity stand = manifestation(user);
        boolean cleared = clearSingle(level, user);
        if (stand != null) {
            cleared |= clearSingle(level, stand);
        }
        if (target != user && target != stand) {
            cleared |= clearSingle(level, target);
        }
        return cleared;
    }

    private static boolean clearSingle(ServerLevel level, LivingEntity target) {
        CompoundTag data = InfiniteSpinState.find(target);
        CompoundTag persistent = target.getPersistentData();
        CompoundTag mirror = persistent.contains(MIRROR, Tag.TAG_COMPOUND) ? persistent.getCompound(MIRROR) : null;
        if (data == null && mirror == null && !target.hasEffect(TuskAddon.INFINITE_SPIN)) {
            return false;
        }

        InfiniteSpinState.clear(level, target);
        persistent.remove(MIRROR);
        target.removeEffect(TuskAddon.INFINITE_SPIN);
        if (data != null && data.getBoolean(OWN_SLOW) || mirror != null && mirror.getBoolean(OWN_SLOW)) {
            clearSlow(level, target);
        }
        if (data != null || mirror != null) {
            syncVisual(target, Long.MIN_VALUE);
        }
        return data != null;
    }

    private static void clearAfterDeath(LivingEntity target) {
        if (target.level() instanceof ServerLevel level && body(target) != target) {
            clearSingle(level, target);
        } else {
            clear(target);
        }
    }

    private static void clearSlow(ServerLevel level, LivingEntity target) {
        MobEffectInstance current = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (current == null || current.getAmplifier() != SLOW_AMPLIFIER || current.isInfiniteDuration()
                || current.getDuration() > SLOW_DURATION || current.isVisible() || current.isAmbient() || !current.showIcon()) {
            return;
        }

        MobEffectInstance hidden = current.hiddenEffect;
        while (hidden != null && !hidden.isInfiniteDuration() && hidden.getDuration() <= 0) {
            hidden = hidden.hiddenEffect;
        }
        if (hidden != null && target.isAlive()) {
            target.forceAddEffect(hidden, null);
            if (target.getEffect(MobEffects.MOVEMENT_SLOWDOWN) == hidden) {
                syncEffect(level, target, hidden);
                return;
            }
        }
        if (target.removeEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
            level.getChunkSource().broadcast(target,
                    new ClientboundRemoveMobEffectPacket(target.getId(), MobEffects.MOVEMENT_SLOWDOWN));
        }
    }

    private static boolean hasLoveTrain(LivingEntity target) {
        return BuiltInRegistries.MOB_EFFECT.getHolder(LOVE_TRAIN).map(target::hasEffect).orElse(false);
    }

    // A mirror lasts while its user's rotation runs beside it in the same world.
    @Nullable
    private static CompoundTag mirroredState(LivingEntity stand) {
        LivingEntity user = body(stand);
        if (user == stand || !mirrors(stand) || !user.isAlive() || !stand.isAlive() || user.level() != stand.level()) {
            return null;
        }
        CompoundTag data = InfiniteSpinState.find(user);
        return data != null && (data.getBoolean(InfiniteSpinState.GOLDEN) || !hasLoveTrain(user)) ? data : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity target) || !(target.level() instanceof ServerLevel level)
                || !target.isAlive()) {
            return;
        }
        LivingEntity user = body(target);
        if (user != target) {
            migrate(level, target, user);
            if (!mirrors(target)) {
                return;
            }
            CompoundTag data = mirroredState(target);
            if (data != null) {
                mirror(level, user, target, data.getBoolean(InfiniteSpinState.GOLDEN));
            } else {
                clearSingle(level, target);
            }
            return;
        }
        CompoundTag data = InfiniteSpinState.find(target);
        if (data == null) {
            return;
        }

        boolean golden = data.getBoolean(InfiniteSpinState.GOLDEN);
        if (!golden && hasLoveTrain(target)) {
            clear(target);
            return;
        }
        MobEffectInstance effect = restoreEffect(level, target, golden);
        if (effect != null) {
            boolean paused = InfiniteSpinRules.paused(target);
            if (paused) {
                releaseSlow(level, target, data);
            } else {
                if (golden && !InfiniteSpinState.pullPaused(level, target, data)) {
                    pullToNail(level, target, data);
                }
                refreshSlow(level, target, data);
            }
            mirror(level, target, manifestation(target), golden);
            if (!paused && target.tickCount % PULSE_INTERVAL == 0) {
                pulse(level, target, data);
            }
        }
    }

    // Only the body's server post-tick applies motion. The damage pulse also runs in the mob effect tick.
    private static void pullToNail(ServerLevel level, LivingEntity target, CompoundTag data) {
        Vec3 anchor = InfiniteSpinState.nailAnchor(data, level);
        if (anchor == null) {
            return;
        }
        Vec3 offset = anchor.subtract(target.position().add(0, target.getBbHeight() * 0.4F, 0));
        double distanceSqr = offset.lengthSqr();
        if (!Double.isFinite(distanceSqr) || distanceSqr <= NAIL_SLACK * NAIL_SLACK) {
            return;
        }
        Vec3 motion = target.getDeltaMovement();
        Vec3 next = motion.add(offset.normalize().scale(NAIL_PULL));
        // An already faster target can turn or slow down, but the pull cannot raise its speed further.
        double limit = Math.max(NAIL_SPEED_LIMIT, motion.length());
        if (next.lengthSqr() > limit * limit) {
            next = next.normalize().scale(limit);
        }
        target.setDeltaMovement(next);
        target.hurtMarked = true;
    }

    @Nullable
    private static MobEffectInstance restoreEffect(ServerLevel level, LivingEntity target, boolean golden) {
        MobEffectInstance current = target.getEffect(TuskAddon.INFINITE_SPIN);
        if (current != null && current.isInfiniteDuration()) {
            return current;
        }
        MobEffectInstance effect = installEffect(target, golden);
        if (effect != null) {
            syncSpin(level, target, effect);
        }
        return effect;
    }

    @Override
    public void onEffectAdded(LivingEntity target, int amplifier) {
        super.onEffectAdded(target, amplifier);
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        LivingEntity user = body(target);
        if (InfiniteSpinState.find(user) != null || hasLoveTrain(user)) {
            return;
        }
        if (user != target) {
            if (!user.isAlive() || user.level() != target.level()) {
                return;
            }
            mirrorData(target);
        }
        InfiniteSpinState.start(level, user, null, false, 0);
        MobEffectInstance effect = user == target ? target.getEffect(TuskAddon.INFINITE_SPIN)
                : restoreEffect(level, user, false);
        if (effect != null && user == target) {
            syncSpin(level, target, effect);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLoveTrainAdded(MobEffectEvent.Added event) {
        if (!event.getEffectInstance().getEffect().is(LOVE_TRAIN)) {
            return;
        }
        LivingEntity target = event.getEntity();
        CompoundTag data = InfiniteSpinState.find(target);
        if (data != null && !data.getBoolean(InfiniteSpinState.GOLDEN)) {
            clear(target);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onEffectRemoved(MobEffectEvent.Remove event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !event.getEffect().is(TuskAddon.INFINITE_SPIN.getKey())) {
            return;
        }
        CompoundTag data = InfiniteSpinState.find(target);
        boolean held = data != null && target.isAlive()
                && (data.getBoolean(InfiniteSpinState.GOLDEN) || !hasLoveTrain(target))
                || mirroredState(target) != null;
        if (held) {
            event.setCanceled(true);
        } else if (!event.isCanceled() && event.getEffectInstance() != null) {
            level.getChunkSource().broadcast(target, new ClientboundRemoveMobEffectPacket(target.getId(), event.getEffect()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level() instanceof ServerLevel && (active(target) || mirrors(target))) {
            PENDING_DEATHS.put(target, event);
        }
    }

    @SubscribeEvent
    public static void finishDeaths(ServerTickEvent.Post event) {
        var iterator = PENDING_DEATHS.values().iterator();
        while (iterator.hasNext()) {
            LivingDeathEvent death = iterator.next();
            LivingEntity target = death.getEntity();
            if (target.getServer() == event.getServer()) {
                iterator.remove();
                if (!death.isCanceled() && !target.isAlive()) {
                    clearAfterDeath(target);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity target && target.getRemovalReason() == Entity.RemovalReason.KILLED) {
            clearAfterDeath(target);
        }
    }

    /**
     * Mandom puts back beings and not the records here: what began after its point goes, and what was there at the point
     * and has ended since runs on, as after a rewind of the whole world. Other rewinds that leave the records keep a spin.
     */
    @SubscribeEvent
    public static void onRewindApplied(RewindAppliedEvent event) {
        if (!MANDOM_REWIND.equals(event.getSource())) {
            return;
        }
        ServerLevel level = event.getLevel();
        long point = event.getRewindPoint();
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                target -> body(target) == target && !event.isExcluded(target) && !event.sparesTimeAbilityOf(target))) {
            CompoundTag data = InfiniteSpinState.find(victim);
            // An effect that Mandom gives back to a player begins anew here, without its caster.
            if (data == null ? victim.hasEffect(TuskAddon.INFINITE_SPIN) : InfiniteSpinState.beganAfter(data, point)) {
                clear(victim);
                if (victim.isAlive()) {
                    // The effect, its Slowness and the clients follow with the victim's next tick.
                    InfiniteSpinState.resumeFrom(level, victim, point);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof LivingEntity target)
                || !(target.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = body(target) == target ? InfiniteSpinState.find(target) : mirroredState(target);
        if (data == null) {
            return;
        }
        boolean golden = data.getBoolean(InfiniteSpinState.GOLDEN);
        if (golden || !hasLoveTrain(body(target))) {
            MobEffectInstance effect = restoreEffect(level, target, golden);
            if (effect != null) {
                player.connection.send(new ClientboundUpdateMobEffectPacket(target.getId(), effect, false));
                PacketDistributor.sendToPlayer(player, new TuskSpinVisualPayload(target.getUUID(), startedAt(target)));
                MobEffectInstance slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                if (slow != null) {
                    player.connection.send(new ClientboundUpdateMobEffectPacket(target.getId(), slow, false));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        syncPlayer(event.getEntity());
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        syncPlayer(event.getEntity());
    }

    private static void syncPlayer(LivingEntity target) {
        if (target instanceof ServerPlayer player && active(player) && (isGolden(player) || !hasLoveTrain(player))) {
            PacketDistributor.sendToPlayer(player, new TuskSpinVisualPayload(player.getUUID(), startedAt(player)));
        }
    }

    private static void syncSpin(ServerLevel level, LivingEntity target, MobEffectInstance effect) {
        syncEffect(level, target, effect);
        syncVisual(target, startedAt(target));
    }

    private static void syncEffect(ServerLevel level, LivingEntity target, MobEffectInstance effect) {
        level.getChunkSource().broadcast(target, new ClientboundUpdateMobEffectPacket(target.getId(), effect, false));
    }

    private static void syncVisual(LivingEntity target, long start) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, new TuskSpinVisualPayload(target.getUUID(), start));
    }

    private static final class SpinIntegration {
        private static final Method APPLY = resolve(
                "applyInfiniteSpinEffect", LivingEntity.class, MobEffectInstance.class, boolean.class);
        private static final Method APPLY_SECONDARY = resolve(
                "applyInfiniteSpinSecondaryEffect", LivingEntity.class, MobEffectInstance.class);

        @Nullable
        private static Method resolve(String name, Class<?>... parameters) {
            if (!ModList.get().isLoaded("rotp_spin")) {
                return null;
            }
            try {
                return Class.forName("rotp.addons.spin.compat.SpinLoveTrain")
                        .getMethod(name, parameters);
            } catch (ClassNotFoundException | NoSuchMethodException missing) {
                LOGGER.warn("Spin is loaded but SpinLoveTrain.{} is missing; Tusk applies Infinite Rotation without it", name, missing);
                return null;
            }
        }
    }
}
